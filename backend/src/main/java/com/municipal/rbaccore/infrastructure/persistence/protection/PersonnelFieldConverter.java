package com.municipal.rbaccore.infrastructure.persistence.protection;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/** 在 JDBC 列边界转换受保护字段，领域与实体调用方仍使用原始业务值。 */
public abstract class PersonnelFieldConverter implements AttributeConverter<String, String> {
  private final PersonnelProtection protection;
  private final String field;

  protected PersonnelFieldConverter(PersonnelProtection protection, String field) {
    this.protection = protection;
    this.field = field;
  }

  /** 写库时生成认证密文。 */
  @Override
  public String convertToDatabaseColumn(String plaintext) {
    return protection.encrypt(field, plaintext);
  }

  /** 加载字段时先验证密文再交给实体。 */
  @Override
  public String convertToEntityAttribute(String ciphertext) {
    return protection.decrypt(field, ciphertext);
  }

  /** 姓名列使用专用认证用途。 */
  @Converter
  public static class Name extends PersonnelFieldConverter {
    /** 将姓名绑定到专用字段用途，避免与其他密文互换。 */
    public Name(PersonnelProtection protection) {
      super(protection, "personnel-name");
    }
  }

  /** 手机号列使用专用认证用途，定位行依赖独立索引。 */
  @Converter
  public static class Phone extends PersonnelFieldConverter {
    /** 手机号密文独立认证，登录索引由人员保护组件维护。 */
    public Phone(PersonnelProtection protection) {
      super(protection, "personnel-phone");
    }
  }

  /** 原始导入列可能包含姓名或手机号，整份记录在 JDBC 边界认证和加密。 */
  @Converter
  public static class Source extends PersonnelFieldConverter {
    /** 将导入原件与人员展示字段分配到独立认证用途。 */
    public Source(PersonnelProtection protection) {
      super(protection, "personnel-source");
    }
  }
}
