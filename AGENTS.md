# Contributor guidance

Use JDK 21 and the checked-in Gradle wrapper in `bridge-mod`. Build the Java classes before running the locked Python tests in `bridge-companion`. See [README.md](README.md) for commands.

Use the mock adapter for automated tests. Never start, stop or alter a user's regular game instance. Live testing requires an explicitly designated, disposable test instance. Keep the bridge bound to loopback. Do not copy tokens, gameplay recordings, chat content, crash dumps or local paths into commits or reports.

For API changes, check both the Java handlers and Python client. Keep tests and the capability manifest consistent. Separate results observed with the mock adapter from results observed in a live game.
