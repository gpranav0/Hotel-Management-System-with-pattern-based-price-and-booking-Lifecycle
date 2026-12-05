# Standalone Hotel Management

The console opens directly to its numbered menu. Swing opens directly to the Rooms tab. Both run with Java 17 or newer and save reservations and guest records to a local file. Neither has user accounts, sign-in, or a PostgreSQL connection.

## Electron desktop

The [Electron app](electron/) opens the deployed hotel website in a desktop window. Use the same account and hotel workspace you use in your browser. An internet connection is required.

[Download the prebuilt desktop packages from GitHub Releases](https://github.com/gpranav0/Hotel-Management-System-with-pattern-based-price-and-booking-Lifecycle/releases/latest). Extract the archive before launching it. The paths below apply when building from source.

### Windows executable

Double-click `standalone/electron/dist/Hotel Management/Hotel Management.exe`. Keep the entire **Hotel Management** folder together when copying it. The executable includes the Electron runtime.

To rebuild it, run `npm.cmd ci` and `npm.cmd run package:win` from `standalone/electron` on Windows with Node.js 22.12 or newer.

### macOS and Linux packages

The archives are in `standalone/electron/dist`.

| System | Archive | How to open it |
| --- | --- | --- |
| Mac with Apple silicon | `hotel-management-mac-arm64.tar.gz` | Extract it and open **Hotel Management.app**. |
| Mac with an Intel processor | `hotel-management-mac-x64.tar.gz` | Extract it and open **Hotel Management.app**. |
| Linux on Intel or AMD | `hotel-management-linux-x64.tar.gz` | Extract it and run `./hotel-management-desktop` from the extracted folder. |
| Linux on ARM64 | `hotel-management-linux-arm64.tar.gz` | Extract it and run `./hotel-management-desktop` from the extracted folder. |

The macOS builds are ad-hoc signed for testing and lack Apple notarization. For public distribution, sign with a Developer ID and notarize the app. The Linux builds use the system libraries provided by a Linux desktop environment.

To rebuild the archives on Linux, WSL, or macOS, run `npm ci` and then `npm run package:linux` or `npm run package:mac` from `standalone/electron`. Append `-- x64` or `-- arm64` to build a single architecture. For an ad-hoc signed Mac build on Linux or WSL, set `RCODESIGN` to the path of the `rcodesign` executable before packaging.

### Run from source

Install Node.js 22.12 or newer. Run these from the repository root in PowerShell.

```powershell
cd standalone/electron
npm.cmd ci
npm.cmd start
```

On later launches, run `npm.cmd start` from the Electron folder.

For local web development, set `$env:HOTEL_WEB_URL = 'http://localhost:8080'` in PowerShell before starting Electron.

To use the offline Electron interface, close the website window and run `npm.cmd run start:offline` from the same folder. Offline mode uses JDK 17 or newer and shares `data/hotel.bin` with Swing and the console. Close any Java app using the file first, or set `HOTEL_DESKTOP_DATA` to a different file path.

## Run in VS Code

Open the repository folder. From the Command Palette, choose **Tasks: Run Task**, then choose **Standalone: Open Console** or **Standalone: Open Swing Desktop**.

## Run from PowerShell

From the repository root, compile with a JDK.

```powershell
javac --release 17 -d standalone/target/classes -sourcepath 'src/main/java;standalone/src/main/java' standalone/src/main/java/org/waypoint/Main.java
```

Run the console or the desktop.

```powershell
java -cp standalone/target/classes org.waypoint.Main --interactive
java -cp standalone/target/classes org.waypoint.Main --gui
```

Both commands use the existing `data/hotel.bin` relative to the repository root. Close one app before opening the other, or pass a different file path after `--interactive` or `--gui`.

## Maven and Docker

Run `mvn -f standalone/pom.xml verify` from the repository root to test and package the local apps. The build reuses the hotel's booking and pricing code from the main project.

To run the console in Docker and keep its data between runs, use the following commands from the repository root. Run Swing directly on your desktop.

```powershell
docker build -t hotel-management .
docker run --rm -it -v hotel-management-data:/app/data hotel-management --interactive
```
