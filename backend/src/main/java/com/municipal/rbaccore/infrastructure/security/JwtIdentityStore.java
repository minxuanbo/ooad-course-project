package com.municipal.rbaccore.infrastructure.security;

import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.security.IdentityTokenStore;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 管理端与外部应用统一使用身份JWT，并以进程内索引支持即时撤销。 */
@Component
@RequiredArgsConstructor
public class JwtIdentityStore implements IdentityTokenStore {
  public static final long EXPIRES_IN = Duration.ofHours(12).toSeconds();
  private final Clock clock;
  private final JwtIdentityCodec jwt;
  private final SecureRandom random = new SecureRandom();
  private final Map<String, Entry> identities = new ConcurrentHashMap<>();
  // 每个改过密码的账号只保留最后一次版本。进程重启时与令牌索引一起清空。
  private final Map<Long, Long> passwordVersions = new HashMap<>();
  // 同码重新登记后，删除前已开始的登录也不能再签发有效令牌。
  private final Map<String, Long> applicationVersions = new HashMap<>();
  private volatile long version;

  /** 身份有效期沿原12小时约定。 */
  public long expiresIn() {
    return EXPIRES_IN;
  }

  /** 在读取账号之前记录版本。耗时的密码验证和 JWT 编码不占用索引锁。 */
  @Override
  public LoginAttempt beginLogin() {
    long started = version;
    return (userId, system) -> issueToken(userId, system, started);
  }

  /** 所有令牌只签身份与单受众，随机jti使同一账号的不同会话可独立撤销。 */
  private String issueToken(Long userId, String system, long started) {
    Instant now = clock.instant();
    identities.entrySet().removeIf(entry -> !entry.getValue().expiresAt().isAfter(now));
    byte[] bytes = new byte[32];
    random.nextBytes(bytes);
    Instant expiresAt = now.plusSeconds(EXPIRES_IN);
    String token =
        jwt.encode(
            userId,
            system,
            now,
            expiresAt,
            Base64.getUrlEncoder().withoutPadding().encodeToString(bytes));
    synchronized (passwordVersions) {
      if (passwordVersions.getOrDefault(userId, 0L) > started
          || applicationVersions.getOrDefault(system, 0L) > started) {
        throw BusinessException.unauthorized();
      }
      identities.put(token, new Entry(userId, expiresAt, system));
    }
    return token;
  }

  /** 读取RBAC管理受众的JWT，账号状态与权限仍须每次访问重新查询。 */
  public Long require(String header) {
    return requireForSystem(header, RbacCatalog.SYSTEM_CODE);
  }

  /** 受众不匹配只拒绝当前请求，不撤销另一个系统仍然有效的身份。 */
  @Override
  public Long requireForSystem(String header, String system) {
    Entry entry = entry(header);
    if (!entry.system().equals(system)) throw BusinessException.unauthorized();
    return entry.userId();
  }

  /** 绑定应用来自已校验的当前会话索引，不信任客户端自报受众。 */
  @Override
  public String system(String header) {
    return entry(header).system();
  }

  /** 只接受尚未过期的服务端身份索引。 */
  private Entry entry(String header) {
    if (header == null || !header.startsWith("Bearer ")) {
      throw new BusinessException(401, "AUTHENTICATION_REQUIRED", "请先登录");
    }
    String token = header.substring(7);
    Entry entry = identities.get(token);
    if (entry == null || !entry.expiresAt().isAfter(clock.instant())) {
      identities.remove(token);
      throw BusinessException.unauthorized();
    }
    jwt.verify(token, entry.userId(), entry.system());
    return entry;
  }

  /** 兼容原退出行为，不新增凭证持久化或认证端点。 */
  public void revoke(String header) {
    if (header != null && header.startsWith("Bearer ")) {
      identities.remove(header.substring(7));
    }
  }

  /** 身份索引仅为运行支撑，不进入核心ER或数据库。 */
  private record Entry(Long userId, Instant expiresAt, String system) {}

  /** 回滚时保留原会话。普通退出仍只撤销请求携带的单个令牌。 */
  @Override
  public void revokeUserAfterCommit(Long userId) {
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          /** 已提交的改密对当前进程的管理端和外部受众一起生效。 */
          @Override
          public void afterCommit() {
            synchronized (passwordVersions) {
              passwordVersions.put(userId, ++version);
              identities.values().removeIf(entry -> entry.userId().equals(userId));
            }
          }
        });
  }

  /** 提交后再清除该应用的令牌，并与正在完成的签发串行，回滚不影响已有会话。 */
  @Override
  public void revokeApplicationAfterCommit(String system) {
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          /** 只影响被删除的受众，保留同一用户在其他应用的登录。 */
          @Override
          public void afterCommit() {
            synchronized (passwordVersions) {
              applicationVersions.put(system, ++version);
              identities.values().removeIf(entry -> entry.system().equals(system));
            }
          }
        });
  }
}
