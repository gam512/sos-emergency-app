-- ============================================
-- PROJECT: SOS SAFE
-- MEMBER 1: HONG GAM
-- BACKEND AND DATABASE
-- ============================================

-- 0. KHOI TAO DATABASE

DROP DATABASE IF EXISTS sos_safe;

CREATE DATABASE sos_safe
CHARACTER SET utf8mb4
COLLATE utf8mb4_unicode_ci;

USE sos_safe;

-- ============================================
-- 1. TAI KHOAN VA HO SO NGUOI DUNG
-- ============================================

CREATE TABLE users (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    full_name VARCHAR(100) NOT NULL,
    email VARCHAR(255) NOT NULL UNIQUE,
    phone VARCHAR(20) UNIQUE,
    password_hash VARCHAR(255),
    avatar_url VARCHAR(500),
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    location_sharing BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
        ON UPDATE CURRENT_TIMESTAMP
);

-- ============================================
-- 2. LIEN HE KHAN CAP
-- ============================================

CREATE TABLE emergency_contacts (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    linked_user_id BIGINT,
    full_name VARCHAR(100) NOT NULL,
    phone VARCHAR(20) NOT NULL,
    email VARCHAR(255),
    relationship VARCHAR(50),
    priority INT NOT NULL DEFAULT 1,
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
        ON UPDATE CURRENT_TIMESTAMP,

    UNIQUE (user_id, phone),
    UNIQUE (id, user_id),

    CHECK (priority >= 1),

    FOREIGN KEY (user_id) REFERENCES users(id)
        ON DELETE CASCADE,

    FOREIGN KEY (linked_user_id) REFERENCES users(id)
        ON DELETE SET NULL
);

-- ============================================
-- 3. VONG TRON AN TOAN
-- ============================================

CREATE TABLE safety_circles (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    name VARCHAR(100) NOT NULL,
    description VARCHAR(255),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,

    UNIQUE (id, user_id),

    FOREIGN KEY (user_id) REFERENCES users(id)
        ON DELETE CASCADE
);

-- ============================================
-- 4. THANH VIEN VONG TRON AN TOAN
-- ============================================

CREATE TABLE safety_circle_members (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    circle_id BIGINT NOT NULL,
    contact_id BIGINT NOT NULL,
    priority INT NOT NULL DEFAULT 1,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,

    UNIQUE (circle_id, contact_id),

    CHECK (priority >= 1),

    FOREIGN KEY (circle_id, user_id)
        REFERENCES safety_circles(id, user_id)
        ON DELETE CASCADE,

    FOREIGN KEY (contact_id, user_id)
        REFERENCES emergency_contacts(id, user_id)
        ON DELETE CASCADE
);

-- ============================================
-- 5. SU KIEN SOS
-- ============================================

CREATE TABLE sos_events (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    event_uuid CHAR(36) NOT NULL UNIQUE,
    user_id BIGINT NOT NULL,

    emergency_type ENUM(
        'FIRE',
        'CRIME',
        'ACCIDENT',
        'MEDICAL',
        'NATURAL_DISASTER',
        'OTHER'
    ) NOT NULL DEFAULT 'OTHER',

    trigger_type ENUM(
        'BUTTON',
        'SHAKE',
        'POWER_BUTTON',
        'DURESS_PIN'
    ) NOT NULL DEFAULT 'BUTTON',

    status ENUM(
        'ACTIVE',
        'CANCELLED',
        'RESOLVED'
    ) NOT NULL DEFAULT 'ACTIVE',

    latitude DECIMAL(10,7),
    longitude DECIMAL(10,7),
    address VARCHAR(500),
    message TEXT,
    audio_url VARCHAR(500),
    is_test BOOLEAN NOT NULL DEFAULT FALSE,
    started_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    ended_at TIMESTAMP NULL,

    UNIQUE (id, user_id),

    CHECK (latitude BETWEEN -90 AND 90),
    CHECK (longitude BETWEEN -180 AND 180),

    FOREIGN KEY (user_id) REFERENCES users(id)
        ON DELETE CASCADE,

    INDEX idx_sos_user_time (user_id, started_at),
    INDEX idx_sos_status (status)
);

-- ============================================
-- 6. VI TRI GPS
-- ============================================

CREATE TABLE sos_locations (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    sos_event_id BIGINT,
    user_id BIGINT NOT NULL,
    latitude DECIMAL(10,7) NOT NULL,
    longitude DECIMAL(10,7) NOT NULL,
    accuracy FLOAT,
    battery_level INT,
    address VARCHAR(500),
    recorded_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,

    CHECK (latitude BETWEEN -90 AND 90),
    CHECK (longitude BETWEEN -180 AND 180),
    CHECK (accuracy >= 0),
    CHECK (battery_level BETWEEN 0 AND 100),

    FOREIGN KEY (user_id) REFERENCES users(id)
        ON DELETE CASCADE,

    FOREIGN KEY (sos_event_id, user_id)
        REFERENCES sos_events(id, user_id)
        ON DELETE CASCADE,

    INDEX idx_location_event_time (
        sos_event_id, recorded_at
    ),

    INDEX idx_location_user_time (
        user_id, recorded_at
    )
);

-- ============================================
-- 7. NGUOI NHAN CANH BAO SOS
-- ============================================

CREATE TABLE sos_recipients (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    sos_event_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    contact_id BIGINT NOT NULL,
    recipient_user_id BIGINT,

    delivery_method ENUM(
        'SMS',
        'PUSH'
    ) NOT NULL,

    status ENUM(
        'PENDING',
        'SENT',
        'DELIVERED',
        'FAILED',
        'ACKNOWLEDGED'
    ) NOT NULL DEFAULT 'PENDING',

    sent_at TIMESTAMP NULL,
    delivered_at TIMESTAMP NULL,
    acknowledged_at TIMESTAMP NULL,
    error_message VARCHAR(500),

    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,

    UNIQUE (
        sos_event_id,
        contact_id,
        delivery_method
    ),

    FOREIGN KEY (sos_event_id, user_id)
        REFERENCES sos_events(id, user_id)
        ON DELETE CASCADE,

    FOREIGN KEY (contact_id, user_id)
        REFERENCES emergency_contacts(id, user_id)
        ON DELETE CASCADE,

    FOREIGN KEY (recipient_user_id)
        REFERENCES users(id)
        ON DELETE SET NULL,

    INDEX idx_recipient_status (status),
    INDEX idx_recipient_user (recipient_user_id)
);

-- ============================================
-- 8. KHOI PHUC MAT KHAU
-- ============================================

CREATE TABLE password_reset_tokens (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    token_hash VARCHAR(255) NOT NULL UNIQUE,
    expires_at DATETIME NOT NULL,
    used_at DATETIME NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,

    FOREIGN KEY (user_id) REFERENCES users(id)
        ON DELETE CASCADE,

    INDEX idx_reset_expiry (expires_at)
);

-- ============================================
-- 9. QUAN LY PHIEN DANG NHAP
-- ============================================

CREATE TABLE user_sessions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    token_hash VARCHAR(255) NOT NULL UNIQUE,
    device_name VARCHAR(255),
    fcm_token VARCHAR(500),
    expires_at DATETIME NOT NULL,
    revoked_at DATETIME NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,

    FOREIGN KEY (user_id) REFERENCES users(id)
        ON DELETE CASCADE,

    INDEX idx_session_expiry (expires_at)
);

-- ============================================
-- 10. DANG NHAP GOOGLE VA FACEBOOK
-- ============================================

CREATE TABLE user_auth_providers (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,

    provider ENUM(
        'GOOGLE',
        'FACEBOOK'
    ) NOT NULL,

    provider_user_id VARCHAR(255) NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,

    UNIQUE (provider, provider_user_id),
    UNIQUE (user_id, provider),

    FOREIGN KEY (user_id) REFERENCES users(id)
        ON DELETE CASCADE
);

-- ============================================
-- 11. DU LIEU MAU DE KIEM THU DATABASE
-- ============================================

-- Tai khoan mau, vo hieu hoa dang nhap
-- Cho den khi co backend tao mat khau bam

INSERT INTO users (
    full_name,
    email,
    phone,
    password_hash,
    is_active
)
VALUES
(
    'Nguyen Van Test',
    'test@example.com',
    NULL,
    NULL,
    FALSE
);

SET @test_user_id = LAST_INSERT_ID();

-- Lien he khan cap gia lap
-- Khong su dung de gui SMS that

INSERT INTO emergency_contacts (
    user_id,
    full_name,
    phone,
    relationship,
    priority,
    is_default
)
VALUES
(@test_user_id, 'Me', 'TEST-001', 'Me', 1, TRUE),
(@test_user_id, 'Bo', 'TEST-002', 'Bo', 2, FALSE),
(@test_user_id, 'Anh Hai', 'TEST-003', 'Anh', 3, FALSE);

-- Vong tron an toan mau

INSERT INTO safety_circles (
    user_id,
    name,
    description
)
VALUES (
    @test_user_id,
    'Gia dinh',
    'Vong tron an toan thu nghiem'
);

SET @test_circle_id = LAST_INSERT_ID();

-- Them lien he vao vong tron

INSERT INTO safety_circle_members (
    user_id,
    circle_id,
    contact_id,
    priority
)
SELECT
    user_id,
    @test_circle_id,
    id,
    priority
FROM emergency_contacts
WHERE user_id = @test_user_id;

-- Su kien SOS mau

INSERT INTO sos_events (
    event_uuid,
    user_id,
    emergency_type,
    trigger_type,
    status,
    latitude,
    longitude,
    address,
    message,
    is_test
)
VALUES (
    UUID(),
    @test_user_id,
    'ACCIDENT',
    'BUTTON',
    'RESOLVED',
    10.7769000,
    106.7009000,
    'TP. Ho Chi Minh',
    'Su kien SOS thu nghiem',
    TRUE
);

SET @test_event_id = LAST_INSERT_ID();

-- Vi tri mau

INSERT INTO sos_locations (
    sos_event_id,
    user_id,
    latitude,
    longitude,
    accuracy,
    battery_level,
    address
)
VALUES (
    @test_event_id,
    @test_user_id,
    10.7769000,
    106.7009000,
    4.0,
    85,
    'TP. Ho Chi Minh'
);

-- Nguoi nhan mau, chua gui canh bao

INSERT INTO sos_recipients (
    sos_event_id,
    user_id,
    contact_id,
    delivery_method,
    status
)
SELECT
    @test_event_id,
    user_id,
    id,
    'PUSH',
    'PENDING'
FROM emergency_contacts
WHERE user_id = @test_user_id;

-- ============================================
-- 12. TAI KHOAN DATABASE CHO BACKEND
-- ============================================

-- Doi mat khau ben duoi thanh mat khau rieng
-- truoc khi chay. Khong dua mat khau len GitHub.

CREATE USER IF NOT EXISTS
    'sos_app'@'localhost'
IDENTIFIED BY 'Change_This_SOS_Password!2026';

GRANT SELECT, INSERT, UPDATE, DELETE
ON sos_safe.*
TO 'sos_app'@'localhost';

-- ============================================
-- 13. KIEM TRA TOAN BO DATABASE
-- ============================================

SHOW TABLES;

SELECT COUNT(*) AS total_tables
FROM information_schema.tables
WHERE table_schema = 'sos_safe'
AND table_type = 'BASE TABLE';

SELECT * FROM users;

SELECT * FROM emergency_contacts;

SELECT * FROM safety_circles;

SELECT * FROM safety_circle_members;

SELECT * FROM sos_events;

SELECT * FROM sos_locations;

SELECT * FROM sos_recipients;

SHOW GRANTS FOR 'sos_app'@'localhost';