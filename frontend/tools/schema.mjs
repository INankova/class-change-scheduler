import { existsSync } from "node:fs";
import { fileURLToPath } from "node:url";

const schema = fileURLToPath(new URL("../../target/openapi.json", import.meta.url));

if (!existsSync(schema)) {
  console.error(
    "The API schema is missing: " + schema + "\n"
    + "It is written by OpenApiSchemaTest, which needs a database container.\n"
    + "Run ./mvnw verify, or ./mvnw test -Dtest=OpenApiSchemaTest, and build again.",
  );
  process.exit(1);
}
