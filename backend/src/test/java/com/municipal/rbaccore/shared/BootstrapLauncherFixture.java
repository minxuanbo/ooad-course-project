package com.municipal.rbaccore.shared;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import org.mockito.MockedConstruction;
import org.springframework.boot.SpringApplication;
import org.springframework.context.support.GenericApplicationContext;

/** 替换测试中的命令启动器并复用已装配的轻量上下文。 */
public final class BootstrapLauncherFixture {
  private BootstrapLauncherFixture() {}

  /** 截止于进程启动边界，确保真实端口调用和文件副作用由命令本身完成。 */
  public static MockedConstruction<SpringApplication> launcher(GenericApplicationContext context) {
    return mockConstruction(SpringApplication.class,
        (application, construction) -> when(application.run(any(String[].class))).thenReturn(context));
  }
}
