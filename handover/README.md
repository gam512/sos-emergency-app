
# SOS SAFE – Backend & Database Handover

## 1. Overview

Project: SOS SAFE – Emergency Assistance Application
Responsibility: Member 1 – Hong Gam
Module: Backend & Database

Technologies:
- Kotlin/JVM
- Ktor Server
- MySQL
- JDBC and HikariCP
- JWT Authentication
- BCrypt
- REST API
- Postman
- Java JDK 21

## 2. Project Structure

sos-emergency-app/
├── app/
├── backend/
├── gradle/
├── handover/
│   ├── README.md
│   ├── sos_safe.sql
│   └── SOS_SAFE.postman_collection.json
├── build.gradle.kts
├── settings.gradle.kts
├── gradlew
└── gradlew.bat

The backend module is integrated into the existing Android
Studio project. The original frontend is retained.

## 3. Requirements

- Android Studio
- Java JDK 21
- MySQL Server
- MySQL Workbench
- Postman

## 4. Database Setup

1. Open MySQL Workbench.
2. Connect to the local MySQL Server.
3. Open handover/sos_safe.sql.
4. Review the SQL script before execution.
5. Execute the script on a new development database.
6. Verify that the sos_safe database contains 10 tables.

Database configuration:
- Host: localhost
- Port: 3306
- Database: sos_safe
- Application user: sos_app

Database tables:

1. users
2. emergency_contacts
3. safety_circles
4. safety_circle_members
5. sos_events
6. sos_locations
7. sos_recipients
8. password_reset_tokens
9. user_sessions
10. user_auth_providers

The application database account requires SELECT, INSERT,
UPDATE and DELETE permissions on sos_safe.*.

WARNING:
Do not execute DROP DATABASE statements on an existing
database containing important data.

Do not commit real database passwords.

## 5. Running the Backend

Open the project in Android Studio.

Open Terminal (PowerShell) at the project root.

Configure the environment variables:

```powershell
$env:SOS_DB_PASSWORD = "YOUR_DATABASE_PASSWORD"
$env:SOS_JWT_SECRET = "YOUR_STABLE_SECRET_AT_LEAST_32_CHARACTERS"
$env:SOS_DEV_RESET = "true"

.\gradlew.bat :backend:run --console=plain
```

Replace the placeholders with your local configuration.
Use the same JWT secret across server restarts if existing
tokens need to remain valid.

Backend URL:

http://localhost:8080

Health check:

GET http://localhost:8080/api/health

Expected response:

Backend OK - MySQL Connected

Keep the backend running while testing APIs.

To stop the backend, press Ctrl + C.

## 6. Android API Integration

For Postman on the backend computer:

http://localhost:8080/

For Android Emulator on the backend computer:

http://10.0.2.2:8080/

If necessary, configure the backend host before starting:

```powershell
$env:SOS_HOST = "0.0.0.0"
```

For physical devices or other computers on the same LAN:

http://SERVER_LAN_IP:8080/

Restrict firewall access to trusted development devices.

Android integration should use Retrofit and OkHttp.

Protected endpoints require:

Authorization: Bearer YOUR_JWT_TOKEN

Content-Type: application/json

Request fields generally use camelCase.
Database row responses generally use snake_case.

Use HTTPS for production deployment.

## 7. Postman Setup

1. Open Postman.
2. Select Import.
3. Import handover/SOS_SAFE.postman_collection.json.
4. Set baseUrl to http://localhost:8080.
5. Register a test account.
6. Login to obtain a JWT token.
7. Store the token in the collection variable named token.
8. Use Bearer Token authentication with {{token}}.
9. Replace resource IDs with actual IDs from API responses.

Use separate sender and recipient tokens when testing
SOS delivery records and authorization.

Do not share real JWT tokens.

## 8. API Endpoints

### Authentication

| Method | Endpoint |
|---|---|
| GET | /api/health |
| POST | /api/auth/register |
| POST | /api/auth/login |
| POST | /api/auth/forgot-password |
| POST | /api/auth/reset-password |
| GET | /api/auth/verify |
| POST | /api/auth/logout |

### User Profile

| Method | Endpoint |
|---|---|
| GET | /api/users/profile |
| PUT | /api/users/profile |

### Emergency Contacts

| Method | Endpoint |
|---|---|
| GET | /api/contacts |
| POST | /api/contacts |
| PUT | /api/contacts/{id} |
| PUT | /api/contacts/{id}/link |
| DELETE | /api/contacts/{id}/link |
| DELETE | /api/contacts/{id} |

### Safety Circles

| Method | Endpoint |
|---|---|
| GET | /api/circles |
| POST | /api/circles |
| PUT | /api/circles/{id} |
| DELETE | /api/circles/{id} |
| GET | /api/circles/{id}/members |
| POST | /api/circles/{id}/members |
| PUT | /api/circles/{id}/members/{contactId} |
| DELETE | /api/circles/{id}/members/{contactId} |

### SOS Events

| Method | Endpoint |
|---|---|
| GET | /api/sos |
| GET | /api/sos/received |
| POST | /api/sos |
| GET | /api/sos/{id} |
| PUT | /api/sos/{id}/status |
| PUT | /api/sos/{id}/audio |
| GET | /api/sos/{id}/recipients |
| POST | /api/sos/{id}/acknowledge |
| GET | /api/sos/{id}/locations |

### Location Management

| Method | Endpoint |
|---|---|
| GET | /api/locations |
| POST | /api/locations |

Total: 34 API endpoints.

## 9. Request Examples

### Register

POST /api/auth/register

```json
{
  "fullName": "Test User",
  "email": "test@example.com",
  "password": "Test123456"
}
```

### Login

POST /api/auth/login

```json
{
  "email": "test@example.com",
  "password": "Test123456"
}
```

### Create Emergency Contact

POST /api/contacts

```json
{
  "fullName": "Test Contact",
  "phone": "0900000099",
  "email": "recipient@example.com",
  "relationship": "Friend",
  "priority": 1
}
```

### Create Safety Circle

POST /api/circles

```json
{
  "name": "Family",
  "description": "Emergency family contacts"
}
```

### Create SOS Event

POST /api/sos

```json
{
  "emergencyType": "OTHER",
  "triggerType": "BUTTON",
  "latitude": 10.7769,
  "longitude": 106.7009,
  "message": "Test SOS",
  "isTest": true
}
```

### Update SOS Status

PUT /api/sos/{id}/status

```json
{
  "status": "RESOLVED"
}
```

### Save Location

POST /api/locations

```json
{
  "sosEventId": 1,
  "latitude": 10.7769,
  "longitude": 106.7009,
  "accuracy": 10,
  "batteryLevel": 80
}
```

Replace sosEventId with an existing SOS event ID
owned by the authenticated user.

## 10. HTTP Status Codes

| Code | Meaning |
|---|---|
| 200 | Successful request |
| 201 | Resource created |
| 400 | Invalid request |
| 401 | Unauthorized |
| 403 | Forbidden |
| 404 | Resource not found |
| 409 | Resource conflict |
| 500 | Internal server error |

Actual status codes depend on endpoint implementation.

## 11. SOS Recipient Testing

1. Register two separate test accounts.
2. Login as the sender.
3. Create an emergency contact with the recipient email.
4. Link the contact using PUT /api/contacts/{id}/link.
5. Create a new SOS event with isTest=true.
6. Login as the recipient.
7. GET /api/sos/received.
8. POST /api/sos/{id}/acknowledge.
9. Login as the sender.
10. GET /api/sos/{id}/recipients.
11. Verify the recipient acknowledgement status.

Use a new SOS event after linking the recipient.
Do not assume previously created events are updated.

## 12. Password Recovery

For local development:

SOS_DEV_RESET=true

For SMTP configuration, the existing backend documentation
specifies the following environment variables:

- SOS_SMTP_HOST
- SOS_SMTP_PORT
- SOS_SMTP_USER
- SOS_SMTP_PASSWORD

Real email delivery has not been verified.

Disable development reset mode before production deployment.

## 13. Testing Status

Manual API testing was performed using Postman.

Verified development functions include:

- Backend and MySQL connectivity
- User registration and login
- JWT authentication
- User profile retrieval
- Emergency contact management
- Safety circle management
- Safety circle member management
- SOS event creation and retrieval
- SOS status updates
- Location storage and retrieval
- Audio URL storage

The Postman collection is included for team testing.

Full automated test coverage and complete Android
integration have not yet been verified.

## 14. Limitations

- Google and Facebook authentication are not implemented.
- Real SMTP email delivery has not been verified.
- Actual SMS and push notification delivery require
  further integration.
- Audio URL storage does not implement audio recording
  or file upload.
- Recipient linking requires a consent mechanism before
  production deployment.
- Android frontend integration and end-to-end testing
  remain team responsibilities.

## 15. Handover Deliverables

- Backend source code
- MySQL database schema: sos_safe.sql
- Postman collection: SOS_SAFE.postman_collection.json
- API documentation and setup instructions: README.md

Status: Ready for development integration and team testing.
