package com.municipal.rbaccore.service.functional.security;

import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.port.security.MaintenanceProtection;
import java.util.function.Function;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 把锁和维护者校验保留在独立的事务代理后，各用例传入自己的鉴权和写入函数。 */
@Service
@RequiredArgsConstructor
public class FunctionalWriteService {
  private final MaintenanceProtection guard;

  /** 延迟求值保证先取得根锁再核验身份，写回和最终校验共享调用方事务。 */
  @Transactional(propagation = Propagation.MANDATORY)
  public <T> T write(Supplier<CurrentIdentity> authenticate, Function<CurrentIdentity, T> change) {
    guard.lock();
    T result = change.apply(authenticate.get());
    guard.retainOne();
    return result;
  }
}
