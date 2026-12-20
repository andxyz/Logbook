// mermaid_fences: checks the ```mermaid fences of Markdown files with agentic-mermaid (am), and renders them in the
// blueprint look for a local preview. Go stdlib only. See docs/diagrams.md
//
// Run: mise run test_diagrams, or mise run docs_diagrams README.md --open
package main

import (
	"bytes"
	"encoding/json"
	"errors"
	"fmt"
	"html/template"
	"os"
	"os/exec"
	"path/filepath"
	"sort"
	"strings"
)

const (
	style  = "blueprint"
	outDir = "build-docs/diagrams"
	usage  = "Usage: go run bin/mermaid_fences.go verify [file.md...]\n       go run bin/mermaid_fences.go render file.md... [--open]"
)

type fence struct {
	line   int
	source string
}

func main() {
	if len(os.Args) < 2 {
		fmt.Fprintln(os.Stderr, usage)
		os.Exit(2)
	}
	am, err := exec.LookPath("am")
	if err != nil {
		fmt.Fprintln(os.Stderr, "am is not on PATH. Install agentic-mermaid on this machine as docs/diagrams.md says")
		os.Exit(1)
	}
	switch os.Args[1] {
	case "verify":
		err = verify(am, os.Args[2:])
	case "render":
		err = render(am, os.Args[2:])
	default:
		fmt.Fprintln(os.Stderr, usage)
		os.Exit(2)
	}
	if err != nil {
		fmt.Fprintln(os.Stderr, err)
		os.Exit(1)
	}
}

func verify(am string, files []string) error {
	if len(files) == 0 {
		var err error
		if files, err = trackedFilesNamingMermaid(); err != nil {
			return err
		}
	}
	failed := 0
	for _, file := range files {
		var stdout, stderr bytes.Buffer
		cmd := exec.Command(am, "verify", file, "--markdown", "--style", style)
		cmd.Stdout, cmd.Stderr = &stdout, &stderr
		err := cmd.Run()
		var exitErr *exec.ExitError
		if err != nil && (!errors.As(err, &exitErr) || (exitErr.ExitCode() != 3 && exitErr.ExitCode() != 4)) {
			return fmt.Errorf("am verify %s: %w\n%s", file, err, stderr.String()) // exit 3 and 4 still print the JSON report
		}
		var report struct {
			Blocks []struct {
				StartLine int              `json:"startLine"`
				OK        bool             `json:"ok"`
				Warnings  []map[string]any `json:"warnings"` // the fields after code and line differ for each code
			} `json:"blocks"`
		}
		if err := json.Unmarshal(stdout.Bytes(), &report); err != nil {
			return fmt.Errorf("am verify %s: cannot read the JSON report: %w\n%s", file, err, stderr.String())
		}
		for _, block := range report.Blocks {
			for _, w := range block.Warnings {
				fmt.Printf("%s:%v %v%s\n", file, w["line"], w["code"], warningDetails(w))
			}
			if !block.OK {
				failed++
				fmt.Printf("%s:%d the diagram failed the check\n", file, block.StartLine)
			}
		}
		fmt.Printf("%s: %d diagrams checked\n", file, len(report.Blocks))
	}
	if failed > 0 {
		return fmt.Errorf("%d diagrams failed the check", failed)
	}
	return nil
}

func warningDetails(w map[string]any) string {
	keys := make([]string, 0, len(w))
	for k := range w {
		if k != "code" && k != "line" && k != "lineIsBlockStart" {
			keys = append(keys, k)
		}
	}
	sort.Strings(keys)
	var details strings.Builder
	for _, k := range keys {
		var value bytes.Buffer
		encoder := json.NewEncoder(&value)
		encoder.SetEscapeHTML(false) // keep -> readable in messages about arrows
		_ = encoder.Encode(w[k])
		fmt.Fprintf(&details, " %s=%s", k, bytes.TrimSpace(value.Bytes()))
	}
	return details.String()
}

type rendered struct {
	File  string
	Line  int
	SVG   string
	Error string
}

func render(am string, args []string) error {
	open := false
	var files []string
	for _, arg := range args {
		if arg == "--open" {
			open = true
		} else {
			files = append(files, arg)
		}
	}
	if len(files) == 0 {
		return errors.New("name one or more Markdown files, for example: mise run docs_diagrams README.md --open")
	}
	if err := os.RemoveAll(outDir); err != nil {
		return err
	}
	if err := os.MkdirAll(outDir, 0o755); err != nil {
		return err
	}
	var results []rendered
	failed := 0
	for _, file := range files {
		fences, err := mermaidFences(file)
		if err != nil {
			return err
		}
		slug := strings.TrimLeft(strings.ReplaceAll(strings.TrimSuffix(filepath.ToSlash(filepath.Clean(file)), ".md"), "/", "-"), "-.")
		for n, f := range fences {
			base := fmt.Sprintf("%s-%d", slug, n+1)
			mmd := filepath.Join(outDir, base+".mmd")
			if err := os.WriteFile(mmd, []byte(f.source), 0o644); err != nil {
				return err
			}
			result := rendered{File: file, Line: f.line, SVG: base + ".svg"}
			cmd := exec.Command(am, "render", mmd, "--format", "svg", "--style", style, "--security", "strict",
				"--output", filepath.Join(outDir, result.SVG))
			if out, err := cmd.CombinedOutput(); err != nil {
				failed++
				result.Error = fmt.Sprintf("%v\n%s", err, out)
				fmt.Fprintf(os.Stderr, "%s:%d the diagram did not render: %s", file, f.line, result.Error)
			}
			results = append(results, result)
		}
	}
	index := filepath.Join(outDir, "index.html")
	page, err := os.Create(index)
	if err != nil {
		return err
	}
	if err := indexPage.Execute(page, results); err != nil {
		_ = page.Close()
		return err
	}
	if err := page.Close(); err != nil {
		return err
	}
	fmt.Printf("%d diagrams in %s\n", len(results), index)
	if open {
		if err := exec.Command("open", index).Run(); err != nil {
			return err
		}
	}
	if failed > 0 {
		return fmt.Errorf("%d diagrams did not render", failed)
	}
	return nil
}

var indexPage = template.Must(template.New("index").Parse(`<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<title>Mermaid fences, blueprint look</title>
<style>
body { font-family: system-ui, sans-serif; margin: 2rem; background: #f6f8fa; }
figure { margin: 0 0 2.5rem; }
figcaption { margin-bottom: 0.5rem; }
img { max-width: 100%; height: auto; }
pre { color: #b00020; white-space: pre-wrap; }
</style>
</head>
<body>
{{range .}}<figure>
<figcaption><code>{{.File}}:{{.Line}}</code></figcaption>
{{if .Error}}<pre>{{.Error}}</pre>{{else}}<img src="{{.SVG}}" alt="Diagram at {{.File}} line {{.Line}}">{{end}}
</figure>
{{else}}<p>No mermaid fences found.</p>
{{end}}</body>
</html>
`))

// trackedFilesNamingMermaid picks files by text, not by fence, so am's own Markdown reader decides what is a diagram.
func trackedFilesNamingMermaid() ([]string, error) {
	out, err := exec.Command("git", "ls-files", "-z", "*.md").Output()
	if err != nil {
		return nil, fmt.Errorf("git ls-files: %w", err)
	}
	var files []string
	for _, file := range strings.Split(strings.TrimRight(string(out), "\x00"), "\x00") {
		if file == "" {
			continue
		}
		data, err := os.ReadFile(file)
		if err != nil {
			return nil, err
		}
		if bytes.Contains(bytes.ToLower(data), []byte("mermaid")) {
			files = append(files, file)
		}
	}
	return files, nil
}

// mermaidFences reads every fenced code block, so a ```mermaid example inside a longer fence is not a diagram.
func mermaidFences(file string) ([]fence, error) {
	data, err := os.ReadFile(file)
	if err != nil {
		return nil, err
	}
	lines := strings.Split(strings.ReplaceAll(string(data), "\r\n", "\n"), "\n")
	var fences []fence
	for i := 0; i < len(lines); i++ {
		marker, info, ok := openingFence(lines[i])
		if !ok {
			continue
		}
		start := i + 1
		var body []string
		for i++; i < len(lines) && !closingFence(lines[i], marker); i++ {
			body = append(body, lines[i])
		}
		if name := strings.Fields(info); len(name) > 0 && strings.EqualFold(name[0], "mermaid") {
			fences = append(fences, fence{line: start, source: strings.Join(body, "\n") + "\n"})
		}
	}
	return fences, nil
}

func openingFence(line string) (marker, info string, ok bool) {
	trimmed := strings.TrimLeft(line, " ")
	if len(line)-len(trimmed) > 3 || len(trimmed) < 3 || (trimmed[0] != '`' && trimmed[0] != '~') {
		return "", "", false
	}
	n := len(trimmed) - len(strings.TrimLeft(trimmed, trimmed[:1]))
	if n < 3 {
		return "", "", false
	}
	info = strings.TrimSpace(trimmed[n:])
	if trimmed[0] == '`' && strings.Contains(info, "`") {
		return "", "", false
	}
	return trimmed[:n], info, true
}

func closingFence(line, marker string) bool {
	trimmed := strings.TrimLeft(line, " ")
	if len(line)-len(trimmed) > 3 {
		return false
	}
	rest := strings.TrimLeft(trimmed, marker[:1])
	return len(trimmed)-len(rest) >= len(marker) && strings.TrimSpace(rest) == ""
}
