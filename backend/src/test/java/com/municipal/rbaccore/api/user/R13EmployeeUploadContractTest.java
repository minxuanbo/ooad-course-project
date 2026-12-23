package com.municipal.rbaccore.api.user;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.municipal.rbaccore.api.shared.error.ApiExceptionHandler;
import com.municipal.rbaccore.service.port.security.RequestContext;
import com.municipal.rbaccore.service.port.user.EmployeeImportUseCase;
import java.io.IOException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/** R13 通过 MVC 核对员工文件预检的上传边界及统一错误响应。 */
class R13EmployeeUploadContractTest {
  private static final String PREVIEW = "/api/users/import/preview";
  private static final int LIMIT = 2 * 1024 * 1024;
  private final EmployeeImportUseCase service = mock(EmployeeImportUseCase.class);
  private MockMvc mvc;

  /** 绑定真实控制器和错误处理器，保留请求追踪号并隔离业务写入。 */
  @BeforeEach
  void setUp() {
    RequestContext requests = mock(RequestContext.class);
    when(requests.requestId()).thenReturn("upload-test");
    mvc = MockMvcBuilders.standaloneSetup(new EmployeeImportController(service))
        .setControllerAdvice(new ApiExceptionHandler(requests)).build();
  }

  /** 缺少表单部分和容器拒绝大文件应有不同提示，均不得执行预检。 */
  @Test
  @DisplayName("TC-R13 缺少文件或容器拒绝超限表单时返回可追踪的 400 响应")
  void R13_rejectsInvalidMultipartForm() throws Exception {
    rejected(multipart(PREVIEW), "请检查请求格式和必填字段");
    MockMultipartFile oversized = spy(new MockMultipartFile("file", new byte[] {1}));
    doThrow(new MaxUploadSizeExceededException(LIMIT)).when(oversized).getSize();
    rejected(multipart(PREVIEW).file(oversized), "导入文件不能超过 2 MiB");
  }

  /** 大于 2 MiB 时不读取文件，恰好达到上限时读取失败不能泄露临时路径。 */
  @Test
  @DisplayName("TC-R13 文件超限与上传内容读取失败分别返回安全提示")
  void R13_rejectsOversizedOrUnreadableFile() throws Exception {
    MockMultipartFile file = spy(new MockMultipartFile("file", new byte[] {1}));
    doReturn(LIMIT + 1L).when(file).getSize();
    rejected(multipart(PREVIEW).file(file), "请选择非空且不超过 2 MiB 的 Excel 文件");
    verify(file, never()).getBytes();
    doReturn((long) LIMIT).when(file).getSize();
    doThrow(new IOException("internal/upload.xlsx")).when(file).getBytes();
    rejected(multipart(PREVIEW).file(file), "无法读取上传文件，请重新选择文件");
  }

  /** 错误响应只提供公开提示和对应请求标识。 */
  private void rejected(RequestBuilder request, String message) throws Exception {
    mvc.perform(request)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_ARGUMENT"))
        .andExpect(jsonPath("$.message").value(message))
        .andExpect(jsonPath("$.requestId").value("upload-test"))
        .andExpect(jsonPath("$.data").doesNotExist());
    verifyNoInteractions(service);
  }
}
