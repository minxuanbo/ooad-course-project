package com.municipal.rbaccore.service.port.error;

/** 人员资料或直接授权关系未通过认证，当前请求不能继续。 */
public class PersonnelDataException extends BusinessException {
  public static final String CODE = "PERSONNEL_DATA_INVALID";

  /** 返回统一错误，避免披露哪条记录或哪种保护校验出现异常。 */
  public PersonnelDataException() {
    super(500, CODE, "人员或授权关系完整性校验失败");
  }

  /** JPA 字段转换异常可能带有持久化包装，审计沿用实际拒绝原因。 */
  public static PersonnelDataException find(Throwable failure) {
    for (Throwable current = failure; current != null; current = current.getCause()) {
      if (current instanceof PersonnelDataException data) return data;
      if (current == current.getCause()) break;
    }
    return null;
  }
}
