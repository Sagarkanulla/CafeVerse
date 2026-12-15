# CafeVerse deployment

This package is for a single server running Docker Compose. The included WAR can also be deployed separately to Tomcat 10.1 with Java 17 or newer. The source archive contains templates only. When working from source, build the WAR and copy WEB-INF/release/cafe.war into this folder first.

1. Point your domain's DNS to the server. Make TCP ports 80 and 443 available to Caddy. Keep the Tomcat connector private.
2. Copy .env.example to .env and set CAFE_DOMAIN to the hostname alone. Generate a different random secret for each other variable, using at least 32 random bytes encoded in hexadecimal per value. Keep .env private. Set the database password before first startup and keep it stable.
3. Run `docker compose config --quiet`, then `docker compose up -d`. Use `docker compose logs` to check startup. Caddy handles HTTPS. Verify the site at https://your-domain/cafe/ and the administrator page at /cafe/admin.html.
4. Create test cafés and orders before listing real businesses. Print QRs only after confirming the final address on a phone. Test role access, payments at the counter, sales, translations, kitchen updates and browser sound permissions.
5. Back up the cafe-data volume with the application stopped. Test restoring it separately. Use `docker compose down` to stop the stack while retaining volumes. Never add -v unless intentionally erasing the data.

The database starts empty except for a demo café. No local customer records, uploaded photos, or secrets are included. Keep one Tomcat instance for the file-backed database and in-process kitchen events. Dates use Asia/Kolkata. The admin badge represents manual verification. Add access throttling, recovery, privacy controls, review moderation, monitoring and storage quotas before opening registration broadly. This template has not been run against a public domain.
