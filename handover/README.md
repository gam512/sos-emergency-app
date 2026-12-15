# SOS SAFE – Backend handover

## Run (PowerShell)
Set SOS_DB_PASSWORD to your existing database password and SOS_JWT_SECRET to a stable secret of at least 32 characters. Run ` .\gradlew.bat :backend:run --console=plain `.
Default host: 127.0.0.1. Android emulator: set SOS_HOST=0.0.0.0 and use http://10.0.2.2:8080. For LAN testing use the server LAN IP and restrict firewall access. Do not expose HTTP publicly; use HTTPS in production.

## Database handover
The original ZIP contains no SQL schema. Export the existing verified schema with MySQL Workbench (Data Export, select sos_safe, Dump Structure Only), or `mysqldump -u root -p --no-data --databases sos_safe > sos_safe.sql` from cmd.exe. Do not drop the existing database. Create a restricted sos_app account with SELECT, INSERT, UPDATE, DELETE grants on sos_safe.* and configure its password via environment.

## Email
For local tests SOS_DEV_RESET=true prints a token. For real email unset SOS_DEV_RESET and set SOS_SMTP_HOST, SOS_SMTP_PORT (587 default), SOS_SMTP_USER, SOS_SMTP_PASSWORD. Use a provider app password where required. SMTP delivery is not verified here. Never commit credentials.

## Recipient test
Register two test accounts. Login as sender, create contact with recipient email, PUT contacts/{id}/link with that email. Create a test SOS (isTest=true). Login as recipient, GET sos/received, POST sos/{id}/acknowledge. Login as sender and GET sos/{id}/recipients to verify ACKNOWLEDGED. Linking uses matching registered email, not recipient consent; add invitation/acceptance before production. No actual push/SMS is sent by these routes.

## Postman
Import SOS_SAFE.postman_collection.json. Set email/password and IDs to your test data. Login saves token. Use separate accounts for authorization tests. Requests that delete data must only use test IDs. Request fields are camelCase; database row responses are snake_case. POST creates generally return 201 and id; auth login returns 200 and token. Protected routes require Bearer JWT.

## Endpoints
- `GET /api/health`
- `POST /api/auth/register` — body: `{"fullName": "Test User", "email": "{{email}}", "password": "{{password}}"}`
- `POST /api/auth/login` — body: `{"email": "{{email}}", "password": "{{password}}"}`
- `POST /api/auth/forgot-password` — body: `{"email": "{{email}}"}`
- `POST /api/auth/reset-password` — body: `{"token": "{{resetToken}}", "password": "NewTest123456"}`
- `GET /api/auth/verify`
- `POST /api/auth/logout`
- `GET /api/users/profile`
- `PUT /api/users/profile` — body: `{"fullName": "Test User"}`
- `GET /api/contacts`
- `POST /api/contacts` — body: `{"fullName": "Test Contact", "phone": "TEST-001", "email": "{{recipientEmail}}"}`
- `PUT /api/contacts/{id}` — body: `{"fullName": "Updated"}`
- `PUT /api/contacts/{id}/link` — body: `{"email": "{{recipientEmail}}"}`
- `DELETE /api/contacts/{id}/link`
- `DELETE /api/contacts/{id}`
- `GET /api/circles`
- `POST /api/circles` — body: `{"name": "Family"}`
- `PUT /api/circles/{id}` — body: `{"name": "Family Updated"}`
- `DELETE /api/circles/{id}`
- `GET /api/circles/{id}/members`
- `POST /api/circles/{id}/members` — body: `{"contactId": 1, "priority": 1}`
- `PUT /api/circles/{id}/members/{contactId}` — body: `{"priority": 2}`
- `DELETE /api/circles/{id}/members/{contactId}`
- `GET /api/sos`
- `GET /api/sos/received`
- `POST /api/sos` — body: `{"emergencyType": "OTHER", "triggerType": "BUTTON", "isTest": true}`
- `GET /api/sos/{id}`
- `PUT /api/sos/{id}/status` — body: `{"status": "RESOLVED"}`
- `PUT /api/sos/{id}/audio` — body: `{"audioUrl": "https://example.com/test.mp3"}`
- `GET /api/sos/{id}/recipients`
- `POST /api/sos/{id}/acknowledge`
- `GET /api/sos/{id}/locations`
- `GET /api/locations`
- `POST /api/locations` — body: `{"latitude": 10.77, "longitude": 106.7}`
