package com.municipal.rbaccore.r37;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.infrastructure.persistence.repository.JpaWriteErrors;
import com.municipal.rbaccore.service.port.error.BusinessException;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;

/** 验证函数式工程的正常保存返回原值且并发及唯一约束失败翻译为冲突。 */
class R37FunctionalWriteConflictTest {
  /** 正常保存返回原值且并发及唯一约束失败翻译为冲突。 */
  @Test
  @DisplayName("TC-R37 正常保存返回原值且并发及唯一约束失败翻译为冲突")
  void R37_writeConflict() {
    assertEquals("ok", JpaWriteErrors.persist("角色", false, () -> "ok"));
    for (RuntimeException cause : List.of(
        new DataIntegrityViolationException("unique"), new ConcurrencyFailureException("lock"))) {
      BusinessException error = assertThrows(BusinessException.class,
          () -> JpaWriteErrors.persist("角色", false, () -> { throw cause; }));
      assertEquals("DATA_CONFLICT", error.getCode());
    }
  }
}
