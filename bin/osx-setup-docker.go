// osx-setup-docker: repeatable Docker CLI + buildx + Colima (vz + virtiofs) setup for Apple
// Silicon macOS. Go stdlib only; every installed config lives in support/osx_m4/
//
// Run inline oneliner (no compile step): mise x -- go run bin/osx-setup-docker.go --dry-run
package main

import (
	"bufio"
	"bytes"
	"encoding/json"
	"errors"
	"flag"
	"fmt"
	"io/fs"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
	"sort"
	"strings"
	"time"
)

const (
	supportRel    = "support/osx_m4"
	colimaProfile = "default"
	minLima       = "2.3.1" // older versions send AAAA lookups to the DNS server from the last colima start
	lookupName    = "registry-1.docker.io"
	lookupLimit   = 2 * time.Second // a broken AAAA lookup takes 4 s
)

var supportFiles = []string{
	"Brewfile_colima_docker",
	"docker-config.json",
	"colima-defaults.yaml",
	"docker.fish",
	"testcontainers.properties",
}

type step struct {
	name, desc string
	run        func(*setup) error
}

var steps = []step{
	{"brew", "install packages from Brewfile_colima_docker", (*setup).brew},
	{"docker-config", "merge docker-config.json into ~/.docker/config.json", (*setup).dockerConfig},
	{"colima-config", "install colima-defaults.yaml (vz + virtiofs)", (*setup).colimaConfig},
	{"fish", "install docker.fish into ~/.config/fish/conf.d", (*setup).fish},
	{"testcontainers", "install ~/.testcontainers.properties", (*setup).testcontainers},
	{"colima-start", "start colima and use the colima docker context", (*setup).colimaStart},
	{"buildx", "create and select the buildx builder", (*setup).buildx},
	{"verify", "print docker, buildx and compose versions, check Lima and a name lookup in the VM", (*setup).verify},
}

type setup struct {
	root, support, home, colimaHome, builder string
	dryRun, force, yes                       bool
	skip                                     map[string]bool
	in                                       *bufio.Reader
}

func usage() {
	names := make([]string, len(steps))
	for i, st := range steps {
		names[i] = st.name
	}
	fmt.Fprintf(os.Stderr, `Usage: osx-setup-docker [flags]

Set up the Docker CLI, buildx and Colima (vz + virtiofs) on Apple Silicon macOS
using the configs in support/osx_m4. Asks yes/no (y/n) before each step.

Flags:
  -n, --dry-run       print the actions, change nothing (no prompts)
  -y, --yes           answer yes to every prompt
  -f, --force         replace configs that differ from the repo (a .bak copy is kept)
      --skip a,b      skip steps by name
      --builder NAME  buildx builder name (default "multi")
      --root DIR      repo root (default: found from the current directory)

Steps: %s
`, strings.Join(names, ", "))
}

func main() {
	s := &setup{skip: map[string]bool{}, in: bufio.NewReader(os.Stdin)}
	var skip string
	flag.BoolVar(&s.dryRun, "dry-run", false, "")
	flag.BoolVar(&s.dryRun, "n", false, "")
	flag.BoolVar(&s.yes, "yes", false, "")
	flag.BoolVar(&s.yes, "y", false, "")
	flag.BoolVar(&s.force, "force", false, "")
	flag.BoolVar(&s.force, "f", false, "")
	flag.StringVar(&skip, "skip", "", "")
	flag.StringVar(&s.builder, "builder", "multi", "")
	flag.StringVar(&s.root, "root", "", "")
	flag.Usage = usage
	flag.Parse()
	if flag.NArg() > 0 {
		usage()
		os.Exit(2)
	}
	if err := s.parseSkip(skip); err != nil {
		die(err)
	}
	if err := s.preflight(); err != nil {
		die(err)
	}

	for _, st := range steps {
		if s.skip[st.name] {
			logf("skip %s (--skip)", st.name)
			continue
		}
		ok, err := s.confirm(st)
		if err != nil {
			die(err)
		}
		if !ok {
			logf("skip %s", st.name)
			continue
		}
		logf("%s: %s", st.name, st.desc)
		if err := st.run(s); err != nil {
			die(fmt.Errorf("%s: %w", st.name, err))
		}
	}
	logf("done. Open a new fish shell to pick up docker.fish")
}

// --- flow -------------------------------------------------------------------------------------

func (s *setup) parseSkip(list string) error {
	valid := map[string]bool{}
	for _, st := range steps {
		valid[st.name] = true
	}
	for _, name := range strings.Split(list, ",") {
		if name = strings.TrimSpace(name); name == "" {
			continue
		}
		if !valid[name] {
			return fmt.Errorf("--skip: unknown step %q (see --help)", name)
		}
		s.skip[name] = true
	}
	return nil
}

func (s *setup) preflight() error {
	if runtime.GOOS != "darwin" || runtime.GOARCH != "arm64" {
		return errors.New("Apple Silicon macOS only (vz + rosetta config)")
	}
	var err error
	if s.home, err = os.UserHomeDir(); err != nil {
		return err
	}
	if s.root == "" {
		if s.root, err = findRoot(); err != nil {
			return err
		}
	}
	s.support = filepath.Join(s.root, supportRel)
	for _, f := range supportFiles {
		if _, err := os.Stat(filepath.Join(s.support, f)); err != nil {
			return fmt.Errorf("missing %s", filepath.Join(s.support, f))
		}
	}
	s.colimaHome = os.Getenv("COLIMA_HOME")
	if s.colimaHome == "" {
		s.colimaHome = filepath.Join(s.home, ".colima")
	}
	if _, err := exec.LookPath("brew"); err != nil {
		return errors.New("Homebrew not found: https://brew.sh")
	}
	if quiet("brew", "list", "--cask", "docker") {
		warnf("the Docker Desktop cask is installed; it competes for the docker CLI and contexts")
	}
	if s.dryRun {
		logf("dry run: nothing will be changed")
	}
	return nil
}

// Confirm asks before each step
// It accepts yes/y and no/n, case-insensitive, and keeps asking until it gets one of them
func (s *setup) confirm(st step) (bool, error) {
	if s.dryRun || s.yes {
		return true, nil
	}
	for {
		fmt.Printf("==> %s: %s. Run this step? [yes/no] ", st.name, st.desc)
		line, err := s.in.ReadString('\n')
		switch strings.ToLower(strings.TrimSpace(line)) {
		case "y", "yes":
			return true, nil
		case "n", "no":
			return false, nil
		}
		if err != nil {
			fmt.Println()
			return false, errors.New("no answer on stdin; use --yes or --skip for non-interactive runs")
		}
		fmt.Println("Please answer yes (y) or no (n).")
	}
}

// --- steps ------------------------------------------------------------------------------------

func (s *setup) brew() error {
	return s.run("brew", "bundle", "--file="+filepath.Join(s.support, "Brewfile_colima_docker"))
}

// dockerConfig deep-merges the repo keys into ~/.docker/config.json so existing auths survive
func (s *setup) dockerConfig() error {
	dest := filepath.Join(s.home, ".docker", "config.json")
	repo, err := readJSON(filepath.Join(s.support, "docker-config.json"))
	if err != nil {
		return err
	}
	cur := map[string]any{}
	exists := true
	if _, err := os.Stat(dest); errors.Is(err, fs.ErrNotExist) {
		exists = false
	} else if cur, err = readJSON(dest); err != nil {
		return err
	}
	before, _ := json.Marshal(cur)
	merged := merge(cur, repo)
	after, _ := json.Marshal(merged)
	if exists && bytes.Equal(before, after) {
		logf("up to date: %s", dest)
		return nil
	}
	out, err := json.MarshalIndent(merged, "", "  ")
	if err != nil {
		return err
	}
	if exists {
		if err := s.backup(dest); err != nil {
			return err
		}
	}
	return s.write(dest, append(out, '\n'), 0o600)
}

func (s *setup) colimaConfig() error {
	return s.installSupport("colima-defaults.yaml", filepath.Join(s.colimaHome, colimaProfile, "colima.yaml"))
}

func (s *setup) fish() error {
	cfg := os.Getenv("XDG_CONFIG_HOME")
	if cfg == "" {
		cfg = filepath.Join(s.home, ".config")
	}
	return s.installSupport("docker.fish", filepath.Join(cfg, "fish", "conf.d", "docker.fish"))
}

func (s *setup) testcontainers() error {
	tmpl, err := os.ReadFile(filepath.Join(s.support, "testcontainers.properties"))
	if err != nil {
		return err
	}
	content := strings.NewReplacer("__COLIMA_HOME__", s.colimaHome).Replace(string(tmpl))
	return s.install([]byte(content), "testcontainers.properties", filepath.Join(s.home, ".testcontainers.properties"))
}

func (s *setup) colimaStart() error {
	if quiet("colima", "status", "--profile", colimaProfile) {
		logf("colima already running (config changes apply after: colima restart)")
	} else if err := s.run("colima", "start", "--profile", colimaProfile); err != nil {
		return err
	}
	return s.run("docker", "context", "use", "colima")
}

func (s *setup) buildx() error {
	if quiet("docker", "buildx", "inspect", s.builder) {
		logf("buildx builder %q exists", s.builder)
	} else if err := s.run("docker", "buildx", "create", "--name", s.builder, "--driver", "docker-container", "--bootstrap"); err != nil {
		return err
	}
	return s.run("docker", "buildx", "use", s.builder)
}

func (s *setup) verify() error {
	for _, args := range [][]string{{"version"}, {"buildx", "ls"}, {"compose", "version"}} {
		if err := s.run("docker", args...); err != nil {
			return err
		}
	}
	checkLima()
	checkLookup()
	return nil
}

// checkLima warns when Lima is older than minLima. It also runs during --dry-run
func checkLima() {
	out, err := exec.Command("limactl", "--version").Output()
	fields := strings.Fields(string(out)) // "limactl version 2.3.1"
	if err != nil || len(fields) == 0 {
		return
	}
	have := strings.TrimPrefix(fields[len(fields)-1], "v")
	if older(have, minLima) {
		warnf("Lima %s is older than %s; run: brew upgrade lima && colima restart", have, minLima)
		return
	}
	logf("lima %s (minimum %s)", have, minLima)
}

// older compares dotted versions number by number. A part with no leading number counts as 0
func older(have, want string) bool {
	h, w := strings.Split(have, "."), strings.Split(want, ".")
	for i := range w {
		var a, b int
		if i < len(h) {
			_, _ = fmt.Sscanf(h[i], "%d", &a)
		}
		_, _ = fmt.Sscanf(w[i], "%d", &b)
		if a != b {
			return a < b
		}
	}
	return false
}

// checkLookup times one lookup of the A and the AAAA record in the VM. It also runs during --dry-run
func checkLookup() {
	if !quiet("colima", "status", "--profile", colimaProfile) {
		return
	}
	start := time.Now()
	err := exec.Command("colima", "ssh", "--profile", colimaProfile, "--", "getent", "ahosts", lookupName).Run()
	took := time.Since(start).Round(100 * time.Millisecond)
	switch {
	case err != nil:
		warnf("the VM cannot look up %s: %v", lookupName, err)
	case took > lookupLimit:
		warnf("a lookup of %s in the VM took %s; see \"Name lookups in the VM\" in %s/README.md", lookupName, took, supportRel)
	default:
		logf("name lookup in the VM: %s", took)
	}
}

// --- file helpers -----------------------------------------------------------------------------

func (s *setup) installSupport(name, dest string) error {
	content, err := os.ReadFile(filepath.Join(s.support, name))
	if err != nil {
		return err
	}
	return s.install(content, name, dest)
}

// Install writes content to dest if it is missing. A matching file is left alone.
// A file that differs is shown as a diff and only replaced with --force, after a backup
func (s *setup) install(content []byte, srcName, dest string) error {
	cur, err := os.ReadFile(dest)
	switch {
	case err == nil && bytes.Equal(cur, content):
		logf("up to date: %s", dest)
		return nil
	case err == nil && !s.force:
		warnf("%s differs from %s; re-run with --force to replace it", dest, srcName)
		showDiff(dest, content)
		return nil
	case err == nil:
		if err := s.backup(dest); err != nil {
			return err
		}
	case !errors.Is(err, fs.ErrNotExist):
		return err
	}
	return s.write(dest, content, 0o644)
}

func (s *setup) write(dest string, content []byte, perm fs.FileMode) error {
	if s.dryRun {
		fmt.Printf("    [dry-run] write %s\n", dest)
		return nil
	}
	if err := os.MkdirAll(filepath.Dir(dest), 0o755); err != nil {
		return err
	}
	if err := os.WriteFile(dest, content, perm); err != nil {
		return err
	}
	logf("installed: %s", dest)
	return nil
}

func (s *setup) backup(path string) error {
	bak := path + ".bak." + time.Now().Format("20060102150405")
	if s.dryRun {
		fmt.Printf("    [dry-run] backup %s -> %s\n", path, bak)
		return nil
	}
	info, err := os.Stat(path)
	if err != nil {
		return err
	}
	data, err := os.ReadFile(path)
	if err != nil {
		return err
	}
	if err := os.WriteFile(bak, data, info.Mode().Perm()); err != nil {
		return err
	}
	logf("backup: %s", bak)
	return nil
}

func showDiff(dest string, content []byte) {
	tmp, err := os.CreateTemp("", "osx-setup-docker-*")
	if err != nil {
		return
	}
	defer os.Remove(tmp.Name())
	_, _ = tmp.Write(content)
	_ = tmp.Close()
	cmd := exec.Command("diff", "-u", dest, tmp.Name())
	cmd.Stdout, cmd.Stderr = os.Stdout, os.Stderr
	_ = cmd.Run() // exit 1 just means "different"
}

func readJSON(path string) (map[string]any, error) {
	f, err := os.Open(path)
	if err != nil {
		return nil, err
	}
	defer f.Close()
	dec := json.NewDecoder(f)
	dec.UseNumber() // keep numbers exactly as written
	m := map[string]any{}
	if err := dec.Decode(&m); err != nil {
		return nil, fmt.Errorf("parse %s: %w", path, err)
	}
	return m, nil
}

// merge copies src into dst, recursing into nested objects; arrays and scalars are replaced.
func merge(dst, src map[string]any) map[string]any {
	keys := make([]string, 0, len(src))
	for k := range src {
		keys = append(keys, k)
	}
	sort.Strings(keys)
	for _, k := range keys {
		if sm, ok := src[k].(map[string]any); ok {
			if dm, ok := dst[k].(map[string]any); ok {
				dst[k] = merge(dm, sm)
				continue
			}
		}
		dst[k] = src[k]
	}
	return dst
}

// --- process helpers --------------------------------------------------------------------------

func (s *setup) run(name string, args ...string) error {
	if s.dryRun {
		fmt.Printf("    [dry-run] %s %s\n", name, strings.Join(args, " "))
		return nil
	}
	cmd := exec.Command(name, args...)
	cmd.Stdin, cmd.Stdout, cmd.Stderr = os.Stdin, os.Stdout, os.Stderr
	return cmd.Run()
}

// quiet runs a read-only check and reports success. It also runs during --dry-run
func quiet(name string, args ...string) bool {
	if _, err := exec.LookPath(name); err != nil {
		return false
	}
	return exec.Command(name, args...).Run() == nil
}

func findRoot() (string, error) {
	var starts []string
	if wd, err := os.Getwd(); err == nil {
		starts = append(starts, wd)
	}
	if exe, err := os.Executable(); err == nil {
		starts = append(starts, filepath.Dir(exe))
	}
	for _, d := range starts {
		for {
			if _, err := os.Stat(filepath.Join(d, supportRel, supportFiles[0])); err == nil {
				return d, nil
			}
			parent := filepath.Dir(d)
			if parent == d {
				break
			}
			d = parent
		}
	}
	return "", fmt.Errorf("could not find %s from the current directory; pass --root", supportRel)
}

func logf(format string, a ...any)  { fmt.Printf("==> "+format+"\n", a...) }
func warnf(format string, a ...any) { fmt.Fprintf(os.Stderr, "warning: "+format+"\n", a...) }
func die(err error)                 { fmt.Fprintln(os.Stderr, "error:", err); os.Exit(1) }
