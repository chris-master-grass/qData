-- D6 第二阶段，MySQL 8.0.16+，使用 mysql 客户端执行，遇错停止。
-- 目标为 qData 1.6.6 样本库。执行前备份相关表，DDL 会隐式提交。
-- 不复制 DA 等级配置，不创建默认脱敏规则和白名单，不修改角色授权。
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS dg_data_category_cat (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(128) NOT NULL, parent_id BIGINT NOT NULL DEFAULT 0,
    sort_order INT NOT NULL DEFAULT 0, code VARCHAR(64) NOT NULL, description VARCHAR(512),
    valid_flag VARCHAR(1) NOT NULL DEFAULT '1',
    del_flag VARCHAR(1) NOT NULL DEFAULT '0',
    create_by VARCHAR(64), creator_id BIGINT, create_time DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_by VARCHAR(64), updater_id BIGINT, update_time DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    remark VARCHAR(512),
    PRIMARY KEY (id),
    KEY ix_parent (parent_id, del_flag),
    UNIQUE KEY uq_code ((CASE WHEN del_flag='0' THEN code END))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='D6-2 分类目录';

CREATE TABLE IF NOT EXISTS dg_data_level (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(128) NOT NULL, short_name VARCHAR(32) NOT NULL,
    sensitive_level BIGINT DEFAULT NULL, sort_order INT DEFAULT 0,
    description VARCHAR(512), colors VARCHAR(64),
    valid_flag VARCHAR(1) NOT NULL DEFAULT '1',
    del_flag VARCHAR(1) NOT NULL DEFAULT '0',
    create_by VARCHAR(64), creator_id BIGINT, create_time DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_by VARCHAR(64), updater_id BIGINT, update_time DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    remark VARCHAR(512),
    PRIMARY KEY (id),
    CHECK (sensitive_level IS NOT NULL OR valid_flag='0'),
    UNIQUE KEY uq_rank ((CASE WHEN del_flag='0' THEN sensitive_level END)),
    UNIQUE KEY uq_short_name ((CASE WHEN del_flag='0' THEN short_name END))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='D6-2 数据分级';

CREATE TABLE IF NOT EXISTS dg_sensitive_level (
    id BIGINT NOT NULL AUTO_INCREMENT,
    sensitive_level VARCHAR(128) NOT NULL, sensitive_rule VARCHAR(32),
    start_char_loc BIGINT, end_char_loc BIGINT, mask_character VARCHAR(128),
    online_flag VARCHAR(1) NOT NULL DEFAULT '0', description VARCHAR(512),
    valid_flag VARCHAR(1) NOT NULL DEFAULT '1',
    del_flag VARCHAR(1) NOT NULL DEFAULT '0',
    create_by VARCHAR(64), creator_id BIGINT, create_time DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_by VARCHAR(64), updater_id BIGINT, update_time DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    remark VARCHAR(512),
    PRIMARY KEY (id),
    KEY ix_level (sensitive_level, del_flag)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='D6-2 敏感等级';

CREATE TABLE IF NOT EXISTS dg_desensitize_rule (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(128) NOT NULL, data_category_id BIGINT NOT NULL,
    application_scene VARCHAR(128), mask_type VARCHAR(32), replace_rule VARCHAR(32),
    replace_content VARCHAR(512), sort_order INT DEFAULT 0, description VARCHAR(512),
    valid_flag VARCHAR(1) NOT NULL DEFAULT '1',
    del_flag VARCHAR(1) NOT NULL DEFAULT '0',
    create_by VARCHAR(64), creator_id BIGINT, create_time DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_by VARCHAR(64), updater_id BIGINT, update_time DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    remark VARCHAR(512),
    PRIMARY KEY (id),
    UNIQUE KEY uq_rule_category ((CASE WHEN del_flag='0' THEN data_category_id END)),
    KEY ix_category (data_category_id, del_flag)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='D6-2 脱敏规则';

CREATE TABLE IF NOT EXISTS dg_desensitize_interval (
    id BIGINT NOT NULL AUTO_INCREMENT,
    desensitize_rule_id BIGINT NOT NULL, interval_no BIGINT NOT NULL,
    start_num BIGINT NOT NULL, end_num BIGINT NOT NULL,
    valid_flag VARCHAR(1) NOT NULL DEFAULT '1',
    del_flag VARCHAR(1) NOT NULL DEFAULT '0',
    create_by VARCHAR(64), creator_id BIGINT, create_time DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_by VARCHAR(64), updater_id BIGINT, update_time DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    remark VARCHAR(512),
    PRIMARY KEY (id),
    KEY ix_rule (desensitize_rule_id, del_flag, interval_no),
    CHECK (start_num >= 1 AND end_num >= start_num)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='D6-2 脱敏区间';

CREATE TABLE IF NOT EXISTS dg_desensitize_whitelist (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(128) NOT NULL, data_category_id BIGINT NOT NULL,
    effective_category VARCHAR(32), start_time DATETIME, end_time DATETIME,
    sort_order INT DEFAULT 0, description VARCHAR(512),
    valid_flag VARCHAR(1) NOT NULL DEFAULT '1',
    del_flag VARCHAR(1) NOT NULL DEFAULT '0',
    create_by VARCHAR(64), creator_id BIGINT, create_time DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_by VARCHAR(64), updater_id BIGINT, update_time DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    remark VARCHAR(512),
    PRIMARY KEY (id),
    UNIQUE KEY uq_white_category ((CASE WHEN del_flag='0' THEN data_category_id END)),
    KEY ix_category (data_category_id, del_flag)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='D6-2 脱敏白名单';

CREATE TABLE IF NOT EXISTS dg_desensitize_user_rel (
    id BIGINT NOT NULL AUTO_INCREMENT,
    desensitize_id BIGINT NOT NULL, user_id BIGINT NOT NULL, desensitize_name VARCHAR(128),
    user_name VARCHAR(128), effective_category VARCHAR(32),
    valid_flag VARCHAR(1) NOT NULL DEFAULT '1',
    del_flag VARCHAR(1) NOT NULL DEFAULT '0',
    create_by VARCHAR(64), creator_id BIGINT, create_time DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_by VARCHAR(64), updater_id BIGINT, update_time DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    remark VARCHAR(512),
    PRIMARY KEY (id),
    KEY ix_whitelist (desensitize_id, del_flag, user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='D6-2 白名单用户关联';
