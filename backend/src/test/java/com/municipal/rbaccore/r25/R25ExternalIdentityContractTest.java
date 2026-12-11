package com.municipal.rbaccore.r25;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ExternalIdentityContractFixture;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

/** 验证课程应用登录资格独立于教师和学生角色。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-resource-test",
      "app.identity.enabled=true",
      "app.identity.allowed-origins=http://127.0.0.1:5174"
    })
@ActiveProfiles("core-resource-test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class R25ExternalIdentityContractTest extends ExternalIdentityContractFixture {
  /** 统一身份分别返回登录资格与实际角色，留给课程侧入口校验本地档案。 */
  @Test
  @DisplayName("TC-R25 仅获课程登录不产生教师或学生角色，分别授予后立即投影")
  void R25_AdmissionDoesNotInventTeacherOrStudentRoles() {
    fixtureData().role(4L, "course-login", "课程登录资格", "GLOBAL_CUSTOM", null, null, null);
    fixtureData().role(5L, "teacher", "教师", "GLOBAL_CUSTOM", null, null, null);
    fixtureData().role(6L, "student", "学生", "GLOBAL_CUSTOM", null, null, null);
    jdbc.update("INSERT INTO role_permissions(role_id,permission_id) VALUES(4,100),(5,101),(6,102)");
    fixtureData().rolePermissions(4, 5, 6);
    jdbc.update("DELETE FROM user_roles WHERE user_id IN (2,3)");
    jdbc.update("INSERT INTO user_roles(user_id,role_id) VALUES(2,4),(3,4)");
    fixtureData().userRoles(2, 3);

    String teacher = courseLogin();
    String student = courseLogin("r29-unassigned");
    for (String token : List.of(teacher, student)) {
      assertEquals("[\"course-login\"]", request(ME, HttpMethod.GET, token, null, 200).path("roles").toString());
    }
    jdbc.update("INSERT INTO user_roles(user_id,role_id) VALUES(2,5),(3,6)");
    fixtureData().userRoles(2, 3);
    assertEquals("[\"course-login\",\"teacher\"]",
        request(ME, HttpMethod.GET, teacher, null, 200).path("roles").toString());
    assertEquals("[\"course-login\",\"student\"]",
        request(ME, HttpMethod.GET, student, null, 200).path("roles").toString());
  }
}
