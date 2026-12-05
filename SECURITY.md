# Security policy

## Reporting a vulnerability

Please report security issues privately rather than opening a public issue:

- Use GitHub's private vulnerability reporting (the repository's **Security** tab →
  **Report a vulnerability**), or
- contact the maintainer through their GitHub profile.

Please include affected version, device/Android version if relevant, and reproduction
steps. Expect an acknowledgement within a few days; fixes are released as new tagged
versions (releases are immutable and cannot be overwritten).

## Scope notes

Bluetooth control is deliberately *internal* to this app's tile/UI flows. There is no
public broadcast, service, or activity intent that lets other apps toggle Bluetooth —
see `AGENTS.md`. Reports that depend on adding such an endpoint are out of scope by
design; reports that an *existing* exported component (the QS tile service, the
long-press trampoline activity, or the state receiver) can be abused by another app
are very much in scope.
