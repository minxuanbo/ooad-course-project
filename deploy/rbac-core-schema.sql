-- 仅用于新项目独立整改库；由调用方显式选择 rbac_core 数据库。
-- 九张核心表不变，import_sources 为导入来源支撑，不进入核心 ER。
-- 不删除、清空或覆盖已有表；已有结构不符时由 JPA validate 拒绝启动。
CREATE TABLE IF NOT EXISTS departments (
  id BIGINT NOT NULL AUTO_INCREMENT,
  code VARCHAR(100) NOT NULL,
  name VARCHAR(191) NOT NULL,
  parent_id BIGINT,
  type VARCHAR(20) NOT NULL DEFAULT 'DEPARTMENT',
  deleted BIT NOT NULL DEFAULT 0,
  active_name VARCHAR(191) GENERATED ALWAYS AS (IF(deleted=0,TRIM(name),NULL)) STORED,
  PRIMARY KEY (id),
  CONSTRAINT uk_department_code UNIQUE (code),
  CONSTRAINT uk_department_sibling_name UNIQUE (parent_id, active_name),
  CONSTRAINT ck_department_type CHECK (type IN ('HEADQUARTERS','COMPANY','DEPARTMENT','PROJECT')),
  CONSTRAINT ck_department_name CHECK (CHAR_LENGTH(TRIM(name)) BETWEEN 1 AND 100),
  CONSTRAINT fk_department_parent FOREIGN KEY (parent_id) REFERENCES departments(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE IF NOT EXISTS systems (
  id BIGINT NOT NULL AUTO_INCREMENT,
  code VARCHAR(100) NOT NULL,
  name VARCHAR(191) NOT NULL,
  enabled BIT NOT NULL,
  PRIMARY KEY (id),
  CONSTRAINT uk_system_code UNIQUE (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE IF NOT EXISTS roles (
  id BIGINT NOT NULL AUTO_INCREMENT,
  code VARCHAR(100) NOT NULL,
  name VARCHAR(100) NOT NULL,
  enabled BIT NOT NULL,
  management_level INT,
  role_type VARCHAR(24) NOT NULL DEFAULT 'GLOBAL_CUSTOM',
  owner_department_id BIGINT,
  application_id BIGINT,
  permissions_signature VARCHAR(81) NOT NULL,
  PRIMARY KEY (id),
  CONSTRAINT uk_role_code UNIQUE (code)
  ,CONSTRAINT ck_role_level CHECK (management_level BETWEEN 1 AND 5)
  ,CONSTRAINT fk_role_owner_department FOREIGN KEY (owner_department_id) REFERENCES departments(id)
  ,CONSTRAINT fk_role_application FOREIGN KEY (application_id) REFERENCES systems(id)
  ,CONSTRAINT ck_role_scope CHECK (
    (role_type='SYSTEM_BUILTIN' AND management_level IS NOT NULL AND owner_department_id IS NULL AND application_id IS NULL)
    OR (role_type='APPLICATION_PRESET' AND management_level IS NULL AND owner_department_id IS NULL AND application_id IS NOT NULL)
    OR (role_type='DEPARTMENT_CUSTOM' AND management_level IS NULL AND application_id IS NULL)
    OR (role_type='GLOBAL_CUSTOM' AND management_level IS NULL AND owner_department_id IS NULL AND application_id IS NULL)
  )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE IF NOT EXISTS role_department_rules (
  role_id BIGINT NOT NULL,
  department_id BIGINT NOT NULL,
  allowed BIT NOT NULL,
  PRIMARY KEY (role_id, department_id),
  CONSTRAINT fk_department_rule_role FOREIGN KEY (role_id) REFERENCES roles(id) ON DELETE CASCADE,
  CONSTRAINT fk_department_rule_department FOREIGN KEY (department_id) REFERENCES departments(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE IF NOT EXISTS users (
  id BIGINT NOT NULL AUTO_INCREMENT,
  username VARCHAR(100) COLLATE utf8mb4_0900_bin NOT NULL,
  password_hash VARCHAR(100) NOT NULL,
  name VARCHAR(512) NOT NULL,
  phone VARCHAR(192),
  phone_lookup CHAR(64) COLLATE utf8mb4_0900_bin,
  info_signature VARCHAR(81) NOT NULL,
  roles_signature VARCHAR(81) NOT NULL,
  position VARCHAR(191),
  department_id BIGINT NOT NULL,
  enabled BIT NOT NULL,
  PRIMARY KEY (id),
  CONSTRAINT uk_user_username UNIQUE (username),
  CONSTRAINT uk_user_phone UNIQUE (phone_lookup),
  CONSTRAINT fk_user_department FOREIGN KEY (department_id) REFERENCES departments(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE IF NOT EXISTS api_resources (
  id BIGINT NOT NULL AUTO_INCREMENT,
  system_id BIGINT NOT NULL,
  http_method VARCHAR(16) NOT NULL,
  path_template VARCHAR(512) NOT NULL,
  enabled BIT NOT NULL,
  PRIMARY KEY (id),
  CONSTRAINT uk_api_system_method_path UNIQUE (system_id, http_method, path_template),
  CONSTRAINT fk_api_system FOREIGN KEY (system_id) REFERENCES systems(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE IF NOT EXISTS permissions (
  id BIGINT NOT NULL AUTO_INCREMENT,
  system_id BIGINT NOT NULL,
  parent_id BIGINT,
  code VARCHAR(100) NOT NULL,
  name VARCHAR(191) NOT NULL,
  type ENUM('MENU','BUTTON','API') NOT NULL,
  enabled BIT NOT NULL,
  PRIMARY KEY (id),
  CONSTRAINT uk_permission_system_code UNIQUE (system_id, code),
  CONSTRAINT fk_permission_system FOREIGN KEY (system_id) REFERENCES systems(id),
  CONSTRAINT fk_permission_parent FOREIGN KEY (parent_id) REFERENCES permissions(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE IF NOT EXISTS user_roles (
  user_id BIGINT NOT NULL,
  role_id BIGINT NOT NULL,
  PRIMARY KEY (user_id, role_id),
  CONSTRAINT fk_user_role_user FOREIGN KEY (user_id) REFERENCES users(id),
  CONSTRAINT fk_user_role_role FOREIGN KEY (role_id) REFERENCES roles(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE IF NOT EXISTS role_permissions (
  role_id BIGINT NOT NULL,
  permission_id BIGINT NOT NULL,
  PRIMARY KEY (role_id, permission_id),
  CONSTRAINT fk_role_permission_role FOREIGN KEY (role_id) REFERENCES roles(id),
  CONSTRAINT fk_role_permission_permission FOREIGN KEY (permission_id) REFERENCES permissions(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE IF NOT EXISTS role_inheritance (
  role_id BIGINT NOT NULL,
  parent_role_id BIGINT NOT NULL,
  PRIMARY KEY (role_id, parent_role_id),
  KEY ix_role_inheritance_parent (parent_role_id),
  CONSTRAINT fk_role_inheritance_child FOREIGN KEY (role_id) REFERENCES roles(id),
  CONSTRAINT fk_role_inheritance_parent FOREIGN KEY (parent_role_id) REFERENCES roles(id),
  CONSTRAINT ck_role_inheritance_not_self CHECK (role_id <> parent_role_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE IF NOT EXISTS role_constraints (
  id BIGINT NOT NULL AUTO_INCREMENT,
  name VARCHAR(100) NOT NULL,
  relation_kind VARCHAR(24) NOT NULL,
  rule_type VARCHAR(40) NOT NULL,
  scope_kind VARCHAR(16) NOT NULL DEFAULT 'ALL',
  CONSTRAINT ck_role_constraint_scope CHECK (
    scope_kind IN ('ALL','INCLUDE','EXCLUDE') OR (scope_kind='DEPARTMENT' AND relation_kind='USER_ROLE')
  ),
  lower_limit INT,
  upper_limit INT,
  PRIMARY KEY (id),
  CONSTRAINT ck_role_constraint_relation CHECK (relation_kind IN ('USER_ROLE','ROLE_PERMISSION')),
  CONSTRAINT ck_role_constraint_bounds CHECK (
    (lower_limit IS NULL OR lower_limit BETWEEN 0 AND 64)
    AND (upper_limit IS NULL OR upper_limit BETWEEN 1 AND 64)
    AND (lower_limit IS NULL OR upper_limit IS NULL OR lower_limit <= upper_limit)
  )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE IF NOT EXISTS role_constraint_scopes (
  constraint_id BIGINT NOT NULL,
  subject_id BIGINT NOT NULL,
  PRIMARY KEY (constraint_id, subject_id),
  KEY idx_scope_subject (subject_id, constraint_id),
  CONSTRAINT fk_constraint_scopes_rule FOREIGN KEY (constraint_id) REFERENCES role_constraints(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE IF NOT EXISTS role_constraint_roles (
  constraint_id BIGINT NOT NULL,
  role_id BIGINT NOT NULL,
  required_member BIT NOT NULL,
  PRIMARY KEY (constraint_id, role_id),
  CONSTRAINT fk_constraint_roles_rule FOREIGN KEY (constraint_id) REFERENCES role_constraints(id) ON DELETE CASCADE,
  CONSTRAINT fk_constraint_roles_role FOREIGN KEY (role_id) REFERENCES roles(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE IF NOT EXISTS role_constraint_permissions (
  constraint_id BIGINT NOT NULL,
  permission_id BIGINT NOT NULL,
  required_member BIT NOT NULL,
  PRIMARY KEY (constraint_id, permission_id),
  CONSTRAINT fk_constraint_permissions_rule FOREIGN KEY (constraint_id) REFERENCES role_constraints(id) ON DELETE CASCADE,
  CONSTRAINT fk_constraint_permissions_permission FOREIGN KEY (permission_id) REFERENCES permissions(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE IF NOT EXISTS permission_apis (
  permission_id BIGINT NOT NULL,
  api_id BIGINT NOT NULL,
  PRIMARY KEY (permission_id, api_id),
  CONSTRAINT fk_permission_api_permission FOREIGN KEY (permission_id) REFERENCES permissions(id),
  CONSTRAINT fk_permission_api_api FOREIGN KEY (api_id) REFERENCES api_resources(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE IF NOT EXISTS import_sources (
  id BIGINT NOT NULL AUTO_INCREMENT,
  source_type ENUM('ORGANIZATION','EMPLOYEE','BOOTSTRAP') NOT NULL,
  source_key VARCHAR(191) COLLATE utf8mb4_0900_bin NOT NULL,
  file_sha256 VARCHAR(64),
  source_row INT,
  source_json LONGTEXT NOT NULL,
  department_id BIGINT,
  user_id BIGINT,
  PRIMARY KEY (id),
  CONSTRAINT uk_import_source_key UNIQUE (source_type, source_key),
  CONSTRAINT uk_import_source_user UNIQUE (user_id),
  CONSTRAINT fk_import_department FOREIGN KEY (department_id) REFERENCES departments(id),
  CONSTRAINT fk_import_user FOREIGN KEY (user_id) REFERENCES users(id),
  CONSTRAINT ck_import_source_target CHECK (
    (source_type='ORGANIZATION' AND department_id IS NOT NULL AND user_id IS NULL)
    OR (source_type IN ('EMPLOYEE','BOOTSTRAP') AND user_id IS NOT NULL AND department_id IS NULL)
  )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

-- 授权变更和缓存版本同一事务提交。UUID 同时区分不同数据库与重新建库。
CREATE TABLE IF NOT EXISTS authorization_cache_state (
 id TINYINT NOT NULL,
 version CHAR(36) NOT NULL,
 PRIMARY KEY(id),
 CONSTRAINT ck_authorization_cache_singleton CHECK(id=1)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;
INSERT IGNORE INTO authorization_cache_state(id,version) VALUES(1,UUID());

CREATE TRIGGER IF NOT EXISTS cache_departments_insert
 AFTER INSERT ON departments FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_departments_update
 AFTER UPDATE ON departments FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_departments_delete
 AFTER DELETE ON departments FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_systems_insert
 AFTER INSERT ON systems FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_systems_update
 AFTER UPDATE ON systems FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_systems_delete
 AFTER DELETE ON systems FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_roles_insert
 AFTER INSERT ON roles FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_roles_update
 AFTER UPDATE ON roles FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_roles_delete
 AFTER DELETE ON roles FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_role_department_rules_insert
 AFTER INSERT ON role_department_rules FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_role_department_rules_update
 AFTER UPDATE ON role_department_rules FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_role_department_rules_delete
 AFTER DELETE ON role_department_rules FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_users_insert
 AFTER INSERT ON users FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_users_update
 AFTER UPDATE ON users FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_users_delete
 AFTER DELETE ON users FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_api_resources_insert
 AFTER INSERT ON api_resources FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_api_resources_update
 AFTER UPDATE ON api_resources FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_api_resources_delete
 AFTER DELETE ON api_resources FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_permissions_insert
 AFTER INSERT ON permissions FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_permissions_update
 AFTER UPDATE ON permissions FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_permissions_delete
 AFTER DELETE ON permissions FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_user_roles_insert
 AFTER INSERT ON user_roles FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_user_roles_update
 AFTER UPDATE ON user_roles FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_user_roles_delete
 AFTER DELETE ON user_roles FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_role_permissions_insert
 AFTER INSERT ON role_permissions FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_role_permissions_update
 AFTER UPDATE ON role_permissions FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_role_permissions_delete
 AFTER DELETE ON role_permissions FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_role_inheritance_insert
 AFTER INSERT ON role_inheritance FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_role_inheritance_update
 AFTER UPDATE ON role_inheritance FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_role_inheritance_delete
 AFTER DELETE ON role_inheritance FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_role_constraints_insert
 AFTER INSERT ON role_constraints FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_role_constraints_update
 AFTER UPDATE ON role_constraints FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_role_constraints_delete
 AFTER DELETE ON role_constraints FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_role_constraint_scopes_insert
 AFTER INSERT ON role_constraint_scopes FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_role_constraint_scopes_update
 AFTER UPDATE ON role_constraint_scopes FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_role_constraint_scopes_delete
 AFTER DELETE ON role_constraint_scopes FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_role_constraint_roles_insert
 AFTER INSERT ON role_constraint_roles FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_role_constraint_roles_update
 AFTER UPDATE ON role_constraint_roles FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_role_constraint_roles_delete
 AFTER DELETE ON role_constraint_roles FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_role_constraint_permissions_insert
 AFTER INSERT ON role_constraint_permissions FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_role_constraint_permissions_update
 AFTER UPDATE ON role_constraint_permissions FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_role_constraint_permissions_delete
 AFTER DELETE ON role_constraint_permissions FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_permission_apis_insert
 AFTER INSERT ON permission_apis FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_permission_apis_update
 AFTER UPDATE ON permission_apis FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

CREATE TRIGGER IF NOT EXISTS cache_permission_apis_delete
 AFTER DELETE ON permission_apis FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;

-- 可信根由总公司导入来源定位。其余导入记录不影响授权投影。
CREATE TRIGGER IF NOT EXISTS cache_import_sources_insert
 AFTER INSERT ON import_sources FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1
   AND NEW.source_type='ORGANIZATION' AND NEW.source_key='总公司';

CREATE TRIGGER IF NOT EXISTS cache_import_sources_update
 AFTER UPDATE ON import_sources FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1 AND
   ((OLD.source_type='ORGANIZATION' AND OLD.source_key='总公司') OR
    (NEW.source_type='ORGANIZATION' AND NEW.source_key='总公司'));

CREATE TRIGGER IF NOT EXISTS cache_import_sources_delete
 AFTER DELETE ON import_sources FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1
   AND OLD.source_type='ORGANIZATION' AND OLD.source_key='总公司';
