package com.municipal.rbaccore.api.user;

import cn.edu.xmu.clonefactory.util.CloneFactory;
import com.municipal.rbaccore.api.shared.RawResponse;
import com.municipal.rbaccore.api.user.dto.UserCreateDTO;
import com.municipal.rbaccore.api.user.vo.EmployeeImportVO;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.security.Managed;
import com.municipal.rbaccore.service.port.user.EmployeeImportUseCase;
import java.io.IOException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** 独立导入权限覆盖模板、预检与确认；口令只通过确认请求的表单部分提交。 */
@RestController
@RequestMapping("/api/users/import")
@Managed
@RequiredArgsConstructor
public class EmployeeImportController {
  private final EmployeeImportUseCase service;

  /** 只向当前操作者下载允许选用的部门目录，不缓存个性化文件。 */
  @GetMapping("/template")
  @RawResponse
  public ResponseEntity<byte[]> template(
      @RequestHeader(value = "Authorization", required = false)
      String header) {
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
        .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=employees.xlsx")
        .header(HttpHeaders.CACHE_CONTROL, "no-store")
        .body(service.template(header));
  }

  /** 只核对上传文件，不把预检结论作为确认凭证。 */
  @PostMapping(value = "/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public EmployeeImportVO preview(
      @RequestHeader(value = "Authorization", required = false)
      String header,
      @RequestPart("file")
      MultipartFile file) {
    EmployeeImportUseCase.Preview result = service.preview(header, content(file));
    List<EmployeeImportVO.Problem> errors = result.errors().stream()
        .map(error -> CloneFactory.copy((EmployeeImportVO.Problem) null, error)).toList();
    return new EmployeeImportVO(result.total(), result.total() - errors.size(), errors);
  }

  /** 每次确认都提交原文件和初始口令，不接收预检时的人员或授权快照。 */
  @PostMapping(value = "/confirm", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @ResponseStatus(HttpStatus.CREATED)
  public ResponseEntity<EmployeeImportVO.Result> confirm(
      @RequestHeader(value = "Authorization", required = false)
      String header,
      @RequestPart("file")
      MultipartFile file,
      @RequestPart("initialPassword")
      String initialPassword) {
    if (!UserCreateDTO.validInitialPassword(initialPassword)) {
      throw BusinessException.bad("初始密码不能为空且不能超过 72 个 UTF-8 字节");
    }
    int created = service.confirm(header, content(file), initialPassword);
    return ResponseEntity.status(HttpStatus.CREATED).body(new EmployeeImportVO.Result(created));
  }

  /** 文件大小按原始字节核对，读取失败不输出本机路径。 */
  private byte[] content(MultipartFile file) {
    if (file.isEmpty() || file.getSize() > 2 * 1024 * 1024) {
      throw BusinessException.bad("请选择非空且不超过 2 MiB 的 Excel 文件");
    }
    try {
      return file.getBytes();
    } catch (IOException failure) {
      throw BusinessException.bad("无法读取上传文件，请重新选择文件");
    }
  }
}
