# KCube Maven Goals Eclipse Plug-in

Eclipse Plug-in for displaying Maven lifecycle phases and plugin goals in an Ant View-like tree.

## Features
- Register projects by dragging a `pom.xml`, a project folder or an Eclipse project onto the view; the list is kept per workspace
- Display Maven lifecycle phases
- Display Maven plugins and configured executions
- Common goals of well-known plug-ins (e.g. `war:exploded`, `dependency:tree`, `spring-boot:run`) are listed even without an `<execution>`; `war`/`ear` packaging shows the WAR/EAR plug-in even when it is not declared
- Hover over a node to see what the phase/goal does (English, Korean, Japanese, Chinese)
- Double-click a lifecycle phase or plugin goal to run Maven
- Select several goals of a project and run them as one build (e.g. `mvn clean package`)
- Right-click a node to open its `pom.xml` (jumps to the plug-in or execution), its folder or a terminal there
- Run Maven through the local `mvn` executable or the Maven embedded in Eclipse (m2e)
- Debug goals: Maven itself, tests (Surefire/Failsafe) and `spring-boot:run` connect to the Eclipse debugger
- Name and edit favorites, or save a command from *Run with Options* (e.g. "dev build" = `clean install -DskipTests -Pdev`)
- Colored console for external `mvn`, clickable compiler errors, and a notification when a long build finishes
- See the last build of each goal and project in the tree: running, succeeded, failed or cancelled, with its duration; *Stop* and the notification work for external `mvn` and the embedded Maven
- Check profiles in the *Profiles* node to add them (`-P`) to every run of that project and its modules; a command with its own `-P` is left as it is
- Resume a failed multi-module build from the module that failed (right-click, *Resume from :module*)
- Open the test results of a build (Surefire/Failsafe reports) in the Eclipse JUnit view, from the context menu or automatically (preference, off by default)
- Run the test method or class at the cursor of the Java editor with Maven: Alt+Shift+F10 (macOS: Option+Shift+F10) or the editor context menu
- Run goals of several projects one after another in dependency order, stopping at the first failure, or all at the same time
- Run the first nine favorites with Alt+Shift+1..9 (macOS: Option+Shift+1..9); the number is shown next to the favorite and can be changed from its context menu
- Copy the equivalent `mvn -f ...` command (checked profiles and default arguments included) from the context menu to run it in a terminal
- Export favorites to a file and import them in another workspace or on another PC; projects are matched by path, then by groupId:artifactId (the file contains the pom.xml paths)
- Run a module from the root project together with the modules it depends on (`-pl <module> -am`)
- Optionally show plugins inherited from parent POMs (effective POM, view menu)
- Set the Maven executable, `JAVA_HOME` (external and embedded Maven) and default arguments in *Preferences > Maven > Maven Goals*
- Output Maven stdout/stderr to an Eclipse Console
- Run the last goal again with Alt+Shift+F9 (macOS: Option+Shift+F9)
- Refresh the built projects in the workspace when a build finishes (can be turned off in the preferences)
- Reload changed `pom.xml` files automatically, or all of them with *Refresh All* (Cmd/Ctrl+Shift+F5)
- Eclipse 4.x / Java 17+ target (built with `--release 17`)

## Limitations
By default the tree is built by a lightweight reader of each `pom.xml`, **not** from Maven's effective POM, so it can differ from what Maven really runs:
- Only plug-ins declared in `<build><plugins>` (and in profiles' `<build><plugins>`) are shown. `<pluginManagement>` and `<reporting>` entries are not.
- `${...}` references are resolved only from the same file: its `<properties>`, `project.*` / `pom.*` (artifactId, groupId, version, name, parent values) and `project.basedir`. Unresolvable references (system/env variables, settings.xml, profile properties) are shown as-is.
- *Profiles* lists only the profiles declared in the file itself, not those of a parent POM or `settings.xml` (use *Run with Options...* for them).
- Plug-ins and executions that come from a **parent POM** or from Maven's default lifecycle bindings are not listed; profile activation is not evaluated.

To list those inherited plug-ins too, turn on *Show Inherited Plugins (Effective POM)* in the view menu (⋮). They are read through m2e and added to the ones declared in the file:
- Reading can take a while when parent POMs have to be downloaded.
- If a project's effective POM cannot be read, only its declared plug-ins are shown, *Plugins* is marked with ⚠ and the tooltip gives the reason.
- Changes to a parent POM that is not in the tree show up only after *Refresh All*.
- Plug-ins declared in a profile are shown even when that profile is not active.

When a plug-in you need is not shown, run its goals from the *Lifecycle* node or with *Run with Options...*.

## Installation
Requires Eclipse 2023-09 or later with m2e (included in most Eclipse packages) and Java 17+.

1. Help > Install New Software... > Add...
2. Location: `https://leejy-jpg.github.io/kcube-maven-goals-plugin/`
3. Select **KCube Maven Tools** > **KCube Maven Goals**, then finish and restart Eclipse.
4. Open Window > Show View > Other... > **Maven Goals**.
5. Drag a `pom.xml`, a project folder or an Eclipse project onto the view to register it.

> **Note:** The plug-in is not code-signed, so Eclipse shows a "Trust Artifacts" dialog
> ("Do you trust unsigned content of unknown origin?") during installation.
> Select the `com.kcube.mavenview` entries and click **Trust Selected** to continue.
> You do not need to check "Always trust all content".

> **Tip:** If the install tries to download hundreds of unrelated bundles or fails with
> "Can't download artifact ...", uncheck
> **"Contact all update sites during install to find required software"** in the install dialog.
> This is caused by the many update sites registered in your Eclipse, not by this plug-in.
> Also make sure only this site is selected under *Work with*.

## Documentation
- [User manual (Korean)](docs/MANUAL.md)
- [Installation guide (Korean)](docs/INSTALLATION.md)

## Project layout
- `com.kcube.mavenview/` — the plug-in bundle (sources, `plugin.xml`, icons, tests)
- `com.kcube.mavenview.tests/` — unit-test fragment (runs the sources in `com.kcube.mavenview/test/` during `mvn verify`; not shipped)
- `com.kcube.mavenview.feature/` — Eclipse feature
- `com.kcube.mavenview.update-site/` — p2 update site (`category.xml`)

## Build
Requires Maven 3.9+ and JDK 17+.

```bash
mvn clean verify
```

The p2 repository is generated in `com.kcube.mavenview.update-site/target/repository`
(and zipped as `com.kcube.mavenview.update-site-<version>.zip`).
For a quick single-jar build for `dropins`, use `./build.sh` (see [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md)).

## Import (development)
1. Eclipse: File > Import > Existing Projects into Workspace
2. Select the `com.kcube.mavenview` directory.
3. Run `com.kcube.mavenview` as an Eclipse Application.

## License
Apache License 2.0 — see [LICENSE](LICENSE).
