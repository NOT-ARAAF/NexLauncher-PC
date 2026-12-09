# Known issues

| # | Issue | Impact | State |
| --- | --- | --- | --- |
| 1 | Window not tested on Windows | Layout and Windows-only behaviour are unverified | Open. Reports welcome |
| 2 | No installer wizard | Unzip and run; no Start-menu or uninstall entry | Open |
| 3 | `.exe` is not code-signed | SmartScreen warns on first run | Open |
| 4 | Microsoft sign-in needs an Azure client id | Each user must register an app to sign in online | By design. Offline mode works without it |
| 5 | Forge and NeoForge depend on the vendor installers | A change in those installers can break the headless run | Watch upstream |
| 6 | The GitHub Actions workflow has not run | A first-run failure in the workflow is possible | Open |
| 7 | No Windows-specific integration | No Start menu entry, no file associations, no auto-update | Planned |

## Reporting

Use the **Bug report** template. Include:

- engine version (`nexlauncher.bat version`) and Windows version;
- the exact command line;
- console output, with tokens removed;
- the launch log path if the game crashed.

Do not paste `accounts.json`.
