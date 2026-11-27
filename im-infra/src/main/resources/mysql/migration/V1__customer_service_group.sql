-- 客服业务群字段迁移脚本（仅用于已有 MySQL 数据库）
-- 新建数据库会直接执行 mysql/schema.sql，不需要执行本脚本。

ALTER TABLE im_group
    ADD COLUMN group_type VARCHAR(32) DEFAULT 'NORMAL',
    ADD COLUMN tenant_id VARCHAR(64),
    ADD COLUMN customer_user_id BIGINT,
    ADD COLUMN biz_type VARCHAR(32),
    ADD COLUMN biz_key VARCHAR(128),
    ADD COLUMN service_status VARCHAR(32) DEFAULT 'ACTIVE',
    ADD COLUMN bot_user_id BIGINT,
    ADD COLUMN closed_at TIMESTAMP NULL,
    ADD UNIQUE INDEX uk_im_group_service_key (tenant_id, customer_user_id, biz_type, biz_key);
