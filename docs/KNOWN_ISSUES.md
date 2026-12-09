# Known issues

| # | Issue | Impact | State |
| --- | --- | --- | --- |
| 1 | No desktop GUI | The launcher is a terminal program; users must type commands | Open. Next milestone |
| 2 | No signed `.exe` release | There is nothing to double-click yet | Open. `jpackageImage` exists but has not been built on Windows |
| 3 | `jpackageImage` unverified | The task is designed, not proven | Open. Needs one Windows run |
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
