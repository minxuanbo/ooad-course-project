package com.municipal.rbaccore.config;

import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/** 在线和首次授权入口固定装配函数式外壳，没有运行时策略切换。 */
@Configuration(proxyBeanMethods = false)
@ComponentScan("com.municipal.rbaccore.service.functional")
@Import(ImportStrategySelector.class)
public class RuntimeStrategySelector {}
