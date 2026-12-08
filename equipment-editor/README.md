# Equipment editor integration

Source snapshots for the installed BMS equipment report. The live report and
SQLite team database are kept outside this public repository. No database,
private share-link capability, API credential or server backup is published.

The ability metadata updater reads the plugin approved abilities.yml and lore
expressions, and decorates existing crate_sources rows in the report data. It
backs up data/index first. Adapt its local repository/output paths before use.
The builder combines the existing report data with the template/client. Publish
its candidate atomically only after browser validation. Do not replace the shared
database. Comparison values are team proposals; set-wide changes are applied via
abilities.yml and /bmscrateadmin reload (or the in-game set command).

The browser validation intercepts test writes to avoid touching the shared list.
These integration scripts preserve deployment-specific paths from the installed
workspace and are reference snapshots, not a standalone web server package.
