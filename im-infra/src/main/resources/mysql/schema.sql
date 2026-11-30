CREATE TABLE IF NOT EXISTS im_user (
    id BIGINT PRIMARY KEY,
    username VARCHAR(64) NOT NULL,
    nickname VARCHAR(64),
    avatar VARCHAR(255),
    status TINYINT DEFAULT 1,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    department VARCHAR(64) DEFAULT '未分组',
    phone VARCHAR(32),
    CONSTRAINT uk_im_user_username UNIQUE (username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS im_device (
    id BIGINT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    device_id VARCHAR(128) NOT NULL,
    device_type VARCHAR(32) NOT NULL,
    push_token VARCHAR(255),
    last_msg_seq BIGINT DEFAULT 0,
    status TINYINT DEFAULT 1,
    CONSTRAINT uk_im_device_user_device UNIQUE (user_id, device_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS im_group (
    id BIGINT PRIMARY KEY,
    name VARCHAR(128) NOT NULL,
    description VARCHAR(500) DEFAULT '',
    owner_id BIGINT NOT NULL,
    member_count INT DEFAULT 0,
    fanout_mode TINYINT DEFAULT 1,
    fanout_threshold INT DEFAULT 200,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    group_type VARCHAR(32) DEFAULT 'NORMAL',
    tenant_id VARCHAR(64),
    customer_user_id BIGINT,
    biz_type VARCHAR(32),
    biz_key VARCHAR(128),
    service_status VARCHAR(32) DEFAULT 'ACTIVE',
    bot_user_id BIGINT,
    closed_at TIMESTAMP NULL,
    CONSTRAINT uk_im_group_service_key UNIQUE (tenant_id, customer_user_id, biz_type, biz_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS im_group_member (
    group_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    role TINYINT DEFAULT 0,
    status TINYINT DEFAULT 1,
    joined_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (group_id, user_id),
    KEY idx_group_member_user (user_id, group_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS im_conversation (
    id VARCHAR(64) PRIMARY KEY,
    type TINYINT NOT NULL,
    ref_id BIGINT NOT NULL,
    last_msg_seq BIGINT DEFAULT 0,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS im_sequence (
    conversation_id VARCHAR(64) PRIMARY KEY,
    next_seq BIGINT DEFAULT 0
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS im_message (
    id BIGINT PRIMARY KEY,
    conversation_id VARCHAR(64) NOT NULL,
    seq BIGINT NOT NULL,
    sender_id BIGINT NOT NULL,
    msg_type VARCHAR(32) NOT NULL,
    content TEXT,
    attachment_json TEXT,
    extra_json TEXT,
    recalled TINYINT DEFAULT 0,
    edited TINYINT DEFAULT 0,
    updated_at TIMESTAMP NULL DEFAULT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_im_message_conv_seq UNIQUE (conversation_id, seq),
    KEY idx_im_message_conv_created (conversation_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS im_user_inbox (
    id BIGINT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    conversation_id VARCHAR(64) NOT NULL,
    msg_id BIGINT NOT NULL,
    seq BIGINT NOT NULL,
    delivered TINYINT DEFAULT 0,
    is_read TINYINT DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_im_inbox_user_msg UNIQUE (user_id, msg_id),
    CONSTRAINT uk_im_inbox_user_conv_seq UNIQUE (user_id, conversation_id, seq),
    KEY idx_im_inbox_user_conv_seq (user_id, conversation_id, seq)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS im_group_cursor (
    user_id BIGINT NOT NULL,
    group_id BIGINT NOT NULL,
    last_seq BIGINT DEFAULT 0,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, group_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS im_attachment (
    id BIGINT PRIMARY KEY,
    msg_id BIGINT NOT NULL,
    file_name VARCHAR(255),
    object_key VARCHAR(512) NOT NULL,
    url VARCHAR(512) NOT NULL,
    size BIGINT NOT NULL,
    mime_type VARCHAR(128),
    duration INT DEFAULT 0,
    width INT DEFAULT 0,
    height INT DEFAULT 0,
    checksum VARCHAR(64),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_im_attachment_msg (msg_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS im_message_dedupe (
    user_id BIGINT NOT NULL,
    client_msg_id VARCHAR(128) NOT NULL,
    msg_id VARCHAR(64) NOT NULL,
    seq BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, client_msg_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS im_auth_token (
    token VARCHAR(128) PRIMARY KEY,
    user_id BIGINT NOT NULL,
    username VARCHAR(128) NOT NULL,
    role VARCHAR(32) NOT NULL,
    tenant_id VARCHAR(128),
    external_user_id VARCHAR(128),
    issued_at BIGINT NOT NULL,
    expires_at BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_im_auth_token_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS im_conversation_cursor (
    user_id BIGINT NOT NULL,
    conversation_id VARCHAR(64) NOT NULL,
    last_seq BIGINT DEFAULT 0,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, conversation_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS im_cs_rating (
    id BIGINT PRIMARY KEY,
    group_id BIGINT NOT NULL,
    customer_user_id BIGINT NOT NULL,
    score INT NOT NULL,
    comment VARCHAR(1000),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_im_cs_rating_group (group_id),
    KEY idx_im_cs_rating_customer (customer_user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS im_cs_knowledge (
    id BIGINT PRIMARY KEY,
    tenant_id VARCHAR(128) NOT NULL,
    title VARCHAR(256) NOT NULL,
    content VARCHAR(4000) NOT NULL,
    enabled TINYINT DEFAULT 1,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_im_cs_knowledge_tenant (tenant_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
