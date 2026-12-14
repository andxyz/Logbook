export type HostLabel = 'app' | 'www';

export function siblingOrigin(host: string, to: HostLabel): string | null {
  const match = /^(app|www)\.(.+)$/.exec(host);
  return match ? `https://${to}.${match[2]}` : null;
}
