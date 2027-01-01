# Friend Host

Open your single-player world to friends with an invite code.
Client-side mod for **Fabric, Forge and NeoForge**.

## Supported versions

| Minecraft | Fabric | Forge | NeoForge |
|-----------|:------:|:-----:|:--------:|
| 1.20.1    | yes    | yes   | (none exists) |
| 1.20.4    | yes    | yes   | yes |
| 1.21 - 1.21.1 | yes | yes  | yes |
| 1.21.4    | yes    | yes   | yes |

Fabric needs the Fabric API mod. Each build targets the Minecraft version in its file name;
other patch versions are not covered until you add a `versions/<version>.properties` file.

## Build on GitHub (no install needed)
1. Upload ALL the files and folders from this project (including the `.github` folder) to a GitHub repository.
2. Open the **Actions** tab. One build per loader and version starts by itself (about 5 minutes).
3. Open a green run and download the artifact at the bottom, named `friendhost-<loader>-<version>`. Unzip it to get the `.jar`.
4. Put the `.jar` in your `mods` folder. Friends need the same mod for their loader and version to use the Join screen.

## Build on your computer
```
gradle build -Pmc_version=1.21.1 -Ploom.platform=fabric
```
Loaders: `fabric`, `forge`, `neoforge`. The jar is in `build/libs/`.

## Use it
- Host: load your world, press Esc, click **Host for friends**, click **Start hosting**, then **Copy invite code**.
- Friend: on the title screen click **Join with code** and paste the code.
- Friends outside your home network need port forwarding (default 25565) or a tunnel address typed in the address box.
- The invite code is only an address, so a friend does not need the same loader as you. Only the Minecraft version has to match.

## Adding another Minecraft version
1. Copy the closest file in `versions/` and change the versions in it.
2. If `ServerData` or `ConnectScreen.startConnecting` differ, add a `src/compat/<name>/java/com/friendhost/Compat.java` and point `compat=` at it.
3. Add the version to the matrix in `.github/workflows/build.yml`.

If the build fails, copy the red error text from the Actions log and send it back.
