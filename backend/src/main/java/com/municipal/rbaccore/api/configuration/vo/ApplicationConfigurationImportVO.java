package com.municipal.rbaccore.api.configuration.vo;

import java.util.List;

/** 预览解析结果不代表目录已保存。 */
public record ApplicationConfigurationImportVO(List<ApplicationConfigurationPlanVO.ApiVO> apis) {}
