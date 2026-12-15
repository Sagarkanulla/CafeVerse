# CafeVerse • Hyderabad

An open-source café directory and QR ordering app for Java 17+, Tomcat 10.1 and H2. Every listed café has a separate menu, QR, team and order queue. One registered email has one role. Each owner account manages one café.

## First order

1. Select **List your café**. Enter your name, café name, neighbourhood, email and password. Share the QR only after adding items.
2. Save an item with a category, name, rupee price, optional details and a JPEG or PNG photo up to 3 MB and 16 megapixels. Use **Edit** to change prices or uncheck availability to hide an item. The QR stays the same when you edit a menu.
3. Choose **Create worker code**. Give the one-use code privately to one team member. Each new code replaces the last unused one. The worker selects **Log in → Worker → Create an account** and uses a different email. Owners can revoke queue access from **Your team**.
4. Download the QR or print the sign. Scan in a separate browser session to shop as a customer. Customers can browse and build separate carts before signing in. Enter a table label or leave it blank for pickup. Payment is handled at the counter.
5. Owners and workers use **Order queue** to advance orders from New to Preparing, Ready and Completed. The customer tracks progress in **My orders**. The kitchen receives live server events. Select **Enable sound** in each kitchen tab for audible alerts. Both order lists also check for changes every 15 seconds. Customer updates pause while a review is open. The demo shop has sample prices and no assigned kitchen.

## Build from source

Set JAVA_HOME to a JDK 17 or newer and CATALINA_HOME to Tomcat 10.1. Run from the project root in PowerShell. The build fetches H2 and ZXing from Maven Central if absent, verifies SHA-256 checksums and writes WEB-INF/release/cafe.war.

~~~powershell
.\WEB-INF\build.ps1
python WEB-INF/smoke.py
.\WEB-INF\local.ps1 -Wifi
~~~

The Python 3 test runs the WAR with temporary data and a disposable localhost port. Install opencv-python to include QR decoding. Deploy the built WAR to any compatible Tomcat by copying it to webapps/cafe.war. Configure CAFE_PUBLIC_URL to the externally reachable application root including /cafe before starting Tomcat.

## Windows demo

The included launcher starts a separate Tomcat instance in %LOCALAPPDATA%\CafeChat\Tomcat. Open http://localhost:8080/cafe/ on the PC. Without -Wifi the launcher listens only on localhost. Stop an existing instance before changing modes or deploying a rebuild.

~~~powershell
.\WEB-INF\local.ps1 -Stop
.\WEB-INF\local.ps1 -Wifi
~~~

Use the Wi-Fi mode only on a trusted test network with test passwords. The launcher detects the private IPv4 address of the Windows adapter named Wi-Fi. Both devices need to reach each other. Client isolation can block phones. A changed IP requires restarting and printing updated QRs. If needed, run the following as administrator to allow the demo Java process on that Wi-Fi address from the local subnet, or remove the rule afterwards.

~~~powershell
.\WEB-INF\allow-wifi.ps1
.\WEB-INF\allow-wifi.ps1 -Remove
~~~

## Data and hosting

The default database is CATALINA_BASE/data/cafe.mv.db. Back it up with the server stopped. Set CAFE_DB_PASSWORD before first use and keep it unchanged. The local demo defaults to an empty H2 password. Keep the data directory private. Existing CafeVerse accounts remain customer accounts and old dollar orders are archived. Demo items are seeded once from WEB-INF/menu.txt. Real café items are managed through the owner dashboard.

Optional MySQL mode requires Connector/J in Tomcat lib, an empty UTF-8 InnoDB database and CAFE_DB_URL, CAFE_DB_USER and CAFE_DB_PASSWORD. This release was tested with H2 only.

For public use, host at a stable HTTPS address, configure CAFE_PUBLIC_URL, enforce secure cookies, add rate limits, account recovery, backups and upload quotas. Registration is self-service and business identity is unverified. Local Wi-Fi HTTP is for demos only. There is no online payment processing.

MIT license for CafeVerse source. See WEB-INF/NOTICE.txt for dependencies.

## Owner and customer tools

* Open **Appearance & offers** to select Chai, Rose, Pearl or Midnight, set the tagline, configure 1–100 tables, and activate one percentage coupon per café. A blank code disables the offer. Share codes with customers directly.
* Open **Table QRs** to download individual PNGs or print a sheet. A scan prefills an editable table label for that café. The table label helps staff deliver orders. It does not establish physical presence.
* Customers apply coupons and points in their cart. The coupon applies first. Each whole point saves ₹1, up to the remaining bill. Each paid order earns one point for every full ₹20 at that café. Redeemed points are reserved when the order is submitted. Do not accept orders you cannot fulfil since cancellation and refund workflows are not included.
* Collect the displayed total at the counter. Only then use **Confirm payment & complete**. This records the staff confirmation, credits loyalty points, and lets that customer submit one public rating and optional review. No bank transactions are initiated or verified by the app.
* **Sales** shows confirmed payments recorded by this version, net of discounts and points, with average order size, recent sales days and top items. Older orders remain in history. They have no confirmed payment records and are excluded.
* Use the language dropdown to switch the main controls between English, Telugu and Hindi. Browser storage remembers the selection. Owner-written content, customer reviews and some operational messages remain in their original language.

## Platform administration

Open http://localhost:8080/cafe/admin.html on the computer running Tomcat. The local launcher creates a private administrator key in %LOCALAPPDATA%\CafeChat\Tomcat\admin-key.txt when CAFE_ADMIN_KEY is unset. Keep the key private and end the admin session after use. Plain HTTP over Wi-Fi cannot unlock administration. For hosting, set a long random CAFE_ADMIN_KEY and use HTTPS.

Verify the business owner and address independently before adding a badge. Pending cafés remain listed. An administrator can revoke a badge at any time. The platform does not automatically verify business identity.

## Distribution

See deploy/README.md in the source archive for the single-server deployment template. The packaged deployment ZIP includes the built WAR and server configuration. Use the final public URL before printing permanent table signs.
