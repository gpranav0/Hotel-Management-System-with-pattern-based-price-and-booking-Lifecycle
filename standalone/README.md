# Standalone Hotel Management

The console opens directly to its numbered menu. Swing opens directly to the Rooms tab. Both run with Java 17 or newer and save reservations and guest records to a local file. Neither has user accounts, sign-in, or a PostgreSQL connection.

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
