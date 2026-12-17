# Sumac — Food Recipe Sharing System

A Java 17 and JDBC database project with a browser interface. Browse seven recipes, find dishes by ingredient, publish recipes and compare ratings. The application listens on the local computer only.

## Quick start

1. Extract the entire ZIP into a writable folder. Install a **JDK 17 or later** if one is not already installed.
2. On Windows double-click `run.bat`. On macOS or Linux run `sh run.sh`. The launcher compiles the sources with the included libraries and opens [Sumac](http://127.0.0.1:8765/). If the browser stays closed, open that link manually.
3. Click **Sign in → Use demo account** to edit Maqluba or Shakshuka. To test a second user, sign out from the account menu and create an account. The demo email is `ahmad.khalil@example.test` and the password is `SumacDemo26!`. All six example accounts use this demonstration password. Use test data only.
4. Stop the server with Ctrl+C in the launcher window. Changes persist in `data/recipes.mv.db`. To start over, stop the app and rename the data directory as a backup. Set `RECIPE_PORT` before launch to choose a different local port.

## Project files

- Open [pom.xml](pom.xml) as a Maven project in IntelliJ IDEA, NetBeans or Eclipse. Select JDK 17+ and run `recipes.Main` from the project root. Maven may download dependencies during import. The launch scripts run offline.
- [RecipeShare.sql](src/main/resources/database/RecipeShare.sql) contains all tables, keys, constraints, indexes, the summary view, sample data, update and delete examples and reporting queries.
- [Editable UML](design/RecipeShare.drawio) opens in diagrams.net. The six tables correspond to the six classes. The summary view calculates averages and counts.
- [Kitchen.java](src/main/java/recipes/Kitchen.java) holds parameterized queries and business rules. [Main.java](src/main/java/recipes/Main.java) handles requests, sessions and transactions. The HTML, CSS, script and illustration sheet are under `src/main/resources/web`.

## Database setup

By default the launcher initializes an embedded H2 database in PostgreSQL compatibility mode. No separate database service or manual import is needed.

For **PostgreSQL**, create a dedicated empty database named `recipe_share` and grant the connection role permission to create tables in its default schema. The app runs the same script automatically on an empty database. For a manual installation, run the SQL file once in that empty database before starting the app, for example with `psql -v ON_ERROR_STOP=1 -1 -d recipe_share -f src/main/resources/database/RecipeShare.sql`. Existing installations with a users table are never reseeded. Do not run the script again in a populated schema.

From PowerShell, in this directory, set connection variables for the current session.

```powershell
$env:RECIPE_DB_URL = 'jdbc:postgresql://127.0.0.1:5432/recipe_share'
$env:RECIPE_DB_USER = Read-Host 'Database user'
$env:RECIPE_DB_PASSWORD = [System.Net.NetworkCredential]::new('', (Read-Host 'Database password' -AsSecureString)).Password
.\run.bat
```

Close that terminal after use. Opening the launcher in a fresh session uses H2 again. Never commit credentials or a live database.

## Demonstration and checks

- Search for **chicken** and choose **Hard**. Only Maqluba should remain. Clear filters and select **Top rated**. The unrated soup remains visible at the end.
- Enter a new recipe. Type a category or ingredient to create it, or select an existing name. Include at least one ingredient with a positive quantity and unit. Saving is atomic. Editing and deletion require the author's session.
- Open **Lentil Soup**, give it five stars, change to three, then remove the vote. Its rating count goes from zero to one, stays at one, then returns to zero.
- Open **Reports** to see category totals, shared ingredients and recipe rankings. Use **Print / Save PDF** to print or export with the browser.
- Run `run.bat test` on Windows or `sh run.sh test` elsewhere for 21 checks in an isolated, in-memory H2 database. The checks do not modify saved recipes.

The project is intended for a local classroom demonstration. Sessions expire after eight hours or on restart. New dishes use a generic ingredients illustration. The supplied images are illustrative. Minimum ingredient count and author permissions are enforced by the Java service. Direct SQL writers must respect these rules.

## Bundled libraries

Unmodified H2 2.3.232 is distributed under [MPL 2.0](lib/MPL-2.0.txt), with [source available here](https://repo.maven.apache.org/maven2/com/h2database/h2/2.3.232/h2-2.3.232-sources.jar). Gson 2.13.2 is distributed under [Apache 2.0](lib/Apache-2.0.txt). The PostgreSQL JDBC driver 42.7.10 includes its BSD license and third-party notices under META-INF.
