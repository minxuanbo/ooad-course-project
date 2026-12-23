package com.municipal.rbaccore.service.port.configuration;

/** 技术性序列化摘要，不计算授权或组织策略。 */
public interface ApplicationConfigurationCodec {
  /** 对完整当前内容生成稳定摘要，不包含它自身的旧摘要。 */
  String fingerprint(ApplicationConfigurationPlan plan, java.util.List<String> facts);
}
