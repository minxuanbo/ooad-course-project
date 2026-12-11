package com.municipal.rbaccore.shared;

import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.infrastructure.persistence.protection.PersonnelProtection;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;

/** 保留既有隔离夹具的固定标识，并将虚构资料写为当前受保护格式。 */
public record ProtectedFixtureData(JdbcTemplate jdbc, PersonnelProtection protection) {
  /** 通过技术边界装载快照夹具的可信根来源。 */
  public void root(long departmentId) {
    jdbc.update("INSERT INTO import_sources(source_type,source_key,source_json,department_id)"
            + " VALUES('ORGANIZATION','总公司',?,?)",
        protection.encrypt("personnel-source", "[]"), departmentId);
  }

  /** 固定行标识的账号尚无角色，手机号索引与资料签名跟随账号写入。 */
  public void user(Long id, String username, String hash, String name, String phone,
      String position, long departmentId, boolean enabled) {
    String lookup = protection.phoneIndex(phone);
    String infoSignature = userSignature(username, hash, name, phone, lookup, position,
        departmentId, enabled);
    jdbc.update("INSERT INTO users(id,username,password_hash,name,phone,phone_lookup,position,"
            + " department_id,enabled,info_signature,roles_signature) VALUES(?,?,?,?,?,?,?,?,?,?,?)",
        id, username, hash, protection.encrypt("personnel-name", name),
        protection.encrypt("personnel-phone", phone), lookup, position, departmentId, enabled,
        infoSignature, protection.signMembership(UserEntity.ROLE_FACT, username, List.of()));
  }

  /** 固定行标识的角色在夹具加载授权前具有有效的空集签名。 */
  public void role(Long id, String code, String name, String type, Integer level,
      Long departmentId, Long applicationId) {
    jdbc.update("INSERT INTO roles(id,code,name,enabled,role_type,management_level,"
            + "owner_department_id,application_id,permissions_signature) VALUES(?,?,?,1,?,?,?,?,?)",
        id, code, name, type, level, departmentId, applicationId,
        protection.signMembership(RoleEntity.PERMISSION_FACT, code, List.of()));
  }

  /** 完成夹具中指定人员的直接角色集合。 */
  public void userRoles(long... ids) {
    for (long id : ids) {
      String user = jdbc.queryForObject("SELECT username FROM users WHERE id=?", String.class, id);
      List<Long> members = jdbc.queryForList(
          "SELECT role_id FROM user_roles WHERE user_id=?", Long.class, id);
      jdbc.update("UPDATE users SET roles_signature=? WHERE id=?",
          protection.signMembership(UserEntity.ROLE_FACT, user, members), id);
    }
  }

  /** 完成夹具中指定角色的直接权限集合。 */
  public void rolePermissions(long... ids) {
    for (long id : ids) {
      String role = jdbc.queryForObject("SELECT code FROM roles WHERE id=?", String.class, id);
      List<Long> members = jdbc.queryForList(
          "SELECT permission_id FROM role_permissions WHERE role_id=?", Long.class, id);
      jdbc.update("UPDATE roles SET permissions_signature=? WHERE id=?",
          protection.signMembership(RoleEntity.PERMISSION_FACT, role, members), id);
    }
  }

  /** 受保护格式下修改已有隔离账号的手机号，保留其他原始资料。 */
  public void phone(long id, String updatedPhone) {
    java.util.Map<String, Object> row = jdbc.queryForMap(
        "SELECT username,password_hash,name,position,department_id,enabled FROM users WHERE id=?", id);
    String lookup = protection.phoneIndex(updatedPhone);
    String signature = userSignature((String) row.get("username"), (String) row.get("password_hash"),
        protection.decrypt("personnel-name", (String) row.get("name")), updatedPhone, lookup,
        (String) row.get("position"), ((Number) row.get("department_id")).longValue(),
        (Boolean) row.get("enabled"));
    jdbc.update("UPDATE users SET phone=?,phone_lookup=?,info_signature=? WHERE id=?",
        protection.encrypt("personnel-phone", updatedPhone), lookup, signature, id);
  }

  /** 在模拟并发授权提交的同一连接和事务里认证直接权限集合。 */
  public void rolePermissions(Connection connection, long id) throws SQLException {
    String code;
    List<Long> members = new ArrayList<>();
    try (PreparedStatement query = connection.prepareStatement(
        "SELECT r.code,p.permission_id FROM roles r LEFT JOIN role_permissions p ON p.role_id=r.id"
            + " WHERE r.id=?")) {
      query.setLong(1, id);
      try (ResultSet values = query.executeQuery()) {
        if (!values.next()) throw new SQLException("未找到待签名的测试角色");
        code = values.getString(1);
        do {
          Long member = values.getObject(2, Long.class);
          if (member != null) members.add(member);
        } while (values.next());
      }
    }
    try (PreparedStatement update = connection.prepareStatement(
        "UPDATE roles SET permissions_signature=? WHERE id=?")) {
      update.setString(1, protection.signMembership(RoleEntity.PERMISSION_FACT, code, members));
      update.setLong(2, id);
      update.executeUpdate();
    }
  }

  /** 模拟有效的停启用操作，状态变动在夹具中也必须更新签名。 */
  public void enabled(long id, boolean enabled) {
    java.util.Map<String, Object> row = jdbc.queryForMap(
        "SELECT username,password_hash,name,phone,phone_lookup,position,department_id FROM users WHERE id=?", id);
    String signature = userSignature((String) row.get("username"), (String) row.get("password_hash"),
        protection.decrypt("personnel-name", (String) row.get("name")),
        protection.decrypt("personnel-phone", (String) row.get("phone")),
        (String) row.get("phone_lookup"), (String) row.get("position"),
        ((Number) row.get("department_id")).longValue(), enabled);
    jdbc.update("UPDATE users SET enabled=?,info_signature=? WHERE id=?", enabled, signature, id);
  }

  /** 模拟初始工号配置调整，同步更新以工号为签名主体的资料和角色集合。 */
  public void username(long id, String username) {
    jdbc.update("UPDATE users SET username=? WHERE id=?", username, id);
    person(id);
    userRoles(id);
  }

  /** 为已经由测试构造的状态或归属变化更新人员事实签名。 */
  public void person(long id) {
    java.util.Map<String, Object> row = jdbc.queryForMap(
        "SELECT username,password_hash,name,phone,phone_lookup,position,department_id,enabled FROM users WHERE id=?", id);
    String signature = userSignature((String) row.get("username"), (String) row.get("password_hash"),
        protection.decrypt("personnel-name", (String) row.get("name")),
        protection.decrypt("personnel-phone", (String) row.get("phone")),
        (String) row.get("phone_lookup"), (String) row.get("position"),
        ((Number) row.get("department_id")).longValue(), (Boolean) row.get("enabled"));
    jdbc.update("UPDATE users SET info_signature=? WHERE id=?", signature, id);
  }

  /** 旧测试模拟合法的资料更新时写入认证密文，而后更新稳定字段签名。 */
  public void profile(long id, String name, String position) {
    jdbc.update("UPDATE users SET name=?,position=? WHERE id=?",
        protection.encrypt("personnel-name", name), position, id);
    person(id);
  }

  /** 夹具写入相同的稳定字段，并使用无真实人员的合成值。 */
  private String userSignature(String username, String hash, String name, String phone, String lookup,
      String position, long departmentId, boolean enabled) {
    return protection.sign("user-info", username,
        Arrays.asList(hash, name, phone, lookup, position, Long.toString(departmentId),
            enabled ? "1" : "0"));
  }
}
