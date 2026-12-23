package com.municipal.rbaccore.r42;

import com.municipal.rbaccore.bootstrap.BootstrapAuthorizationCommand;
import com.municipal.rbaccore.shared.BootstrapLauncherFixture;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.service.port.bootstrap.AuthorizationBootstrapUseCase;
import com.municipal.rbaccore.service.port.bootstrap.BootstrapReport;
import com.municipal.rbaccore.service.port.bootstrap.InitialRole;
import com.municipal.rbaccore.service.port.bootstrap.RoleBootstrapPlan;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedConstruction;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.mock.env.MockEnvironment;

/** 核对首次授权命令的预检文件和发布边界。 */
@ExtendWith(OutputCaptureExtension.class)
class R42BootstrapCommandTest {
  @TempDir
  Path temporary;

  /** 预检必须转义文本、保留来源行，并在结束后释放上下文。 */
  @Test
  @DisplayName("TC-R42 预检CSV处理引号逗号及独立管理员，完成后关闭上下文")
  void R42_PreviewWritesEscapedCsv(CapturedOutput output) throws Exception {
    AuthorizationBootstrapUseCase service = mock(AuthorizationBootstrapUseCase.class);
    when(service.preview(temporary)).thenReturn(new RoleBootstrapPlan(null,
        List.of(new RoleBootstrapPlan.Assignment("001,\"甲", 7, InitialRole.EMPLOYEE)),
        Map.of("employee", 1L), "manifest"));
    when(service.initialAdminUsername()).thenReturn("root,\"admin");
    Path csv = temporary.resolve("preview.csv");
    GenericApplicationContext context = authorizationContext(service, csv.toString());
    try (MockedConstruction<SpringApplication> applications = BootstrapLauncherFixture.launcher(context)) {
      BootstrapAuthorizationCommand.main(new String[] {"--trace=false"});
      List<String> lines = Files.readAllLines(csv);
      assertEquals("username,role,sourceRow", lines.getFirst());
      assertEquals("\"001,\"\"甲\",\"" + InitialRole.EMPLOYEE.getName() + "\",7", lines.get(1));
      assertEquals("\"root,\"\"admin\",\"" + InitialRole.SYSTEM_ADMIN.getName() + "\",", lines.get(2));
      assertTrue(output.getOut().contains("未写入授权"));
      assertTrue(output.getOut().contains("manifest"));
      verify(service, never()).initialize(any());
      verify(applications.constructed().getFirst()).setWebApplicationType(WebApplicationType.NONE);
    }
    assertFalse(context.isActive());
  }

  /** 已有文件不能覆盖，格式错误也不得生成文件或执行初始化。 */
  @Test
  @DisplayName("TC-R42 预检拒绝覆盖已有清单及非CSV路径，失败仍关闭上下文")
  void R42_PreviewProtectsExistingFiles() throws Exception {
    for (String name : List.of("existing.csv", "wrong.txt")) {
      Path file = temporary.resolve(name);
      Files.writeString(file, "原清单");
      AuthorizationBootstrapUseCase service = mock(AuthorizationBootstrapUseCase.class);
      when(service.preview(temporary)).thenReturn(new RoleBootstrapPlan(null, List.of(), Map.of(), "hash"));
      GenericApplicationContext context = authorizationContext(service, file.toString());
      try (MockedConstruction<SpringApplication> ignored = BootstrapLauncherFixture.launcher(context)) {
        if (name.endsWith(".csv")) {
          assertThrows(FileAlreadyExistsException.class,
              () -> BootstrapAuthorizationCommand.main(new String[0]));
        } else {
          assertThrows(IllegalArgumentException.class,
              () -> BootstrapAuthorizationCommand.main(new String[0]));
        }
        assertEquals("原清单", Files.readString(file));
        verify(service, never()).initialize(any());
      }
      assertFalse(context.isActive());
    }
  }

  /** 未指定预检输出时执行首次发布，只输出脱敏报告。 */
  @Test
  @DisplayName("TC-R42 正式初始化分支输出回执且不生成预检文件")
  void R42_InitializeUsesConfirmedDirectory(CapturedOutput output) throws Exception {
    AuthorizationBootstrapUseCase service = mock(AuthorizationBootstrapUseCase.class);
    when(service.initialize(temporary)).thenReturn(new BootstrapReport(Map.of(), 2, false, "confirmed"));
    GenericApplicationContext context = authorizationContext(service, null);
    try (MockedConstruction<SpringApplication> ignored = BootstrapLauncherFixture.launcher(context)) {
      BootstrapAuthorizationCommand.main(new String[0]);
      assertTrue(output.getOut().contains("manifestSha256=confirmed"));
      verify(service).initialize(temporary);
      verify(service, never()).preview(any());
    }
    assertFalse(context.isActive());
  }

  /** 使用真实轻量上下文装配命令端口；这里只替换启动器，不模拟数据库。 */
  private GenericApplicationContext authorizationContext(AuthorizationBootstrapUseCase service, String preview) {
    MockEnvironment environment = new MockEnvironment().withProperty("rbac.core.source-dir", temporary.toString());
    if (preview != null) environment.setProperty("rbac.core.preview-file", preview);
    GenericApplicationContext context = new GenericApplicationContext();
    context.setEnvironment(environment);
    context.registerBean(AuthorizationBootstrapUseCase.class, () -> service);
    context.refresh();
    return context;
  }
}
