# CafeVerse

**Every café. A different universe.**

CafeVerse is an open-source QR ordering platform for independent cafés in Hyderabad. A customer scans a table sign, browses that café’s menu, and follows their order from the kitchen to the counter.

![CafeVerse café directory](docs/home.png)

## Try the Java edition

Use JDK 17 or later, Tomcat 10.1 and PowerShell 7. Set `JAVA_HOME` and `CATALINA_HOME` to their installation directories. The build downloads H2 and ZXing and checks both file hashes.

```powershell
git clone https://github.com/Sagarkanulla/CafeVerse.git
cd CafeVerse
./WEB-INF/build.ps1
./WEB-INF/local.ps1
```

The launcher is for Windows. Open [the local directory](http://localhost:8080/cafe/) or [the Table 4 demo](http://localhost:8080/cafe/menu.html?c=demo&table=4). To stop the server, run `./WEB-INF/local.ps1 -Stop`. On other platforms, deploy the built `WEB-INF/release/cafe.war` to Tomcat as `webapps/cafe.war`.

## Run a café

| Role | What you can do |
| --- | --- |
| Owner | Register a café, add menu photos and prices, choose a theme, print table QRs, issue worker invitations and review sales. |
| Worker | Follow live kitchen orders, mark items ready and confirm counter payments. |
| Customer | Browse before login, apply a coupon, redeem café points, track orders and review a completed purchase. |
| Administrator | Check business details and grant or revoke verification badges. |

Use separate browser profiles to try different roles. The demo café has no kitchen staff. To test the entire flow, register your own café and add an item first.

![CafeVerse table menu](docs/menu.png)

## Architecture

```mermaid
flowchart LR
    A[Customer or table QR] --> B[Tomcat 10.1]
    C[Owner and kitchen] --> B
    B --> D[Jakarta Servlet and JSP]
    D --> E[(H2 via JDBC)]
    D --> F[ZXing table signs]
    D -->|Server-sent events| C
```

The application uses one Tomcat instance. Each café has its own menu, workers, orders and loyalty balance per customer. Sessions and kitchen event subscriptions live in memory. The database holds orders, photos and account records. The main controls support English, Telugu and Hindi.

## Test and deploy

After building, run `python WEB-INF/smoke.py` with Python 3.10+ for isolated integration tests. Install `opencv-python` for QR decoding. Run `python WEB-INF/package.py` to generate the source and deployment ZIPs.

- [Setup, Wi-Fi demo, administrator access and rewards](WEB-INF/README.md)
- [Single-server deployment with Docker Compose and Caddy](deploy/README.md)
- [Third-party dependencies](WEB-INF/NOTICE.txt)

This edition records staff-confirmed payments at the counter. It does not process online payments. Use test data on local HTTP. Review the hosting checklist before accepting real customer registrations.

## Contributing

Start with an issue describing the café workflow you want to improve. Include test coverage for changes to order totals, permissions or data isolation. Keep credentials, customer data and generated binaries out of pull requests.

Released under the [MIT License](LICENSE).
