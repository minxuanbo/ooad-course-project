package com.municipal.rbaccore.infrastructure.persistence.protection;

import com.municipal.rbaccore.service.port.error.PersonnelDataException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.HexFormat;
import java.util.List;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** 数据库边界的人员字段加密与带密钥索引。 */
@Component
public class PersonnelProtection {
  private static final int NONCE_BYTES = 12;
  private static final int TAG_BITS = 128;
  private static final SecureRandom RANDOM = new SecureRandom();

  private final String version;
  private final SecretKeySpec encryptionKey;
  private final SecretKeySpec integrityKey;

  /** 启动时校验各进程共用的版本和相互独立的密钥。 */
  public PersonnelProtection(Environment environment) {
    String configuredVersion = environment.getProperty("RBAC_PROTECTION_VERSION", "");
    if (!configuredVersion.matches("[a-zA-Z0-9_-]{1,16}")) {
      throw configurationError();
    }
    byte[] encryption = decodeKey(environment.getProperty("RBAC_PROTECTION_AES_KEY", ""));
    byte[] integrity = decodeKey(environment.getProperty("RBAC_PROTECTION_HMAC_KEY", ""));
    if (MessageDigest.isEqual(encryption, integrity)) {
      throw configurationError();
    }
    version = configuredVersion;
    encryptionKey = new SecretKeySpec(encryption, "AES");
    integrityKey = new SecretKeySpec(integrity, "HmacSHA256");
  }

  /** 每个字段使用独立随机 nonce，版本和字段用途随密文一起认证。 */
  public String encrypt(String field, String plaintext) {
    if (plaintext == null) return null;
    byte[] nonce = new byte[NONCE_BYTES];
    RANDOM.nextBytes(nonce);
    try {
      Cipher cipher = cipher(Cipher.ENCRYPT_MODE, field, nonce);
      byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
      byte[] envelope = Arrays.copyOf(nonce, nonce.length + ciphertext.length);
      System.arraycopy(ciphertext, 0, envelope, nonce.length, ciphertext.length);
      return version + "." + Base64.getEncoder().encodeToString(envelope);
    } catch (GeneralSecurityException failure) {
      throw invalidData();
    }
  }

  /** 缺失版本、错误密钥和不通过认证的密文统一拒绝。 */
  public String decrypt(String field, String stored) {
    if (stored == null) return null;
    String prefix = version + ".";
    if (!stored.startsWith(prefix)) throw invalidData();
    try {
      byte[] envelope = Base64.getDecoder().decode(stored.substring(prefix.length()));
      if (envelope.length < NONCE_BYTES + TAG_BITS / Byte.SIZE) throw invalidData();
      byte[] nonce = Arrays.copyOf(envelope, NONCE_BYTES);
      Cipher cipher = cipher(Cipher.DECRYPT_MODE, field, nonce);
      return new String(cipher.doFinal(envelope, NONCE_BYTES, envelope.length - NONCE_BYTES),
          StandardCharsets.UTF_8);
    } catch (IllegalArgumentException | GeneralSecurityException failure) {
      throw invalidData();
    }
  }

  /** 精确索引保留前导零，只有同版本同号码才会得到相同索引。 */
  public String phoneIndex(String phone) {
    if (phone == null) return null;
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(integrityKey);
      mac.update(("rbac:phone-index:" + version + ":").getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(mac.doFinal(phone.getBytes(StandardCharsets.UTF_8)));
    } catch (GeneralSecurityException failure) {
      throw invalidData();
    }
  }

  /** 稳定的有序字段封装区分用途、主体、空值与拼接边界。 */
  public String sign(String purpose, String owner, List<String> fields) {
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(integrityKey);
      updateField(mac, version);
      updateField(mac, purpose);
      updateField(mac, owner);
      for (String field : fields) {
        updateField(mac, field);
      }
      return version + "." + HexFormat.of().formatHex(mac.doFinal());
    } catch (GeneralSecurityException failure) {
      throw invalidData();
    }
  }

  /** 使用固定时间比较，缺失签名与不匹配签名都拒绝。 */
  public void verify(String signature, String purpose, String owner, List<String> fields) {
    String expected = sign(purpose, owner, fields);
    if (signature == null || !MessageDigest.isEqual(
        expected.getBytes(StandardCharsets.UTF_8), signature.getBytes(StandardCharsets.UTF_8))) {
      throw invalidData();
    }
  }

  /** 对完整直接成员集合签名，空集合也有明确的认证值。 */
  public String signMembership(String purpose, String owner, Collection<Long> members) {
    return sign(purpose, owner, orderedMembers(members));
  }

  /** 按与写入一致的主体及顺序核验成员，包含删除至空集的情况。 */
  public void verifyMembership(
      String signature, String purpose, String owner, Collection<Long> members) {
    verify(signature, purpose, owner, orderedMembers(members));
  }

  /** 持久化关联只包含已分配标识的成员，按数字顺序编码。 */
  private static List<String> orderedMembers(Collection<Long> members) {
    return members.stream().sorted().map(String::valueOf).toList();
  }

  /** 长度使用大端 UTF-8 字节数，-1 用于空值。 */
  private static void updateField(Mac mac, String field) {
    byte[] bytes = field == null ? null : field.getBytes(StandardCharsets.UTF_8);
    mac.update(ByteBuffer.allocate(Integer.BYTES).putInt(bytes == null ? -1 : bytes.length).array());
    if (bytes != null) mac.update(bytes);
  }

  /** 将字段用途区分开，防止密文在姓名与手机号两列间复用。 */
  private Cipher cipher(int mode, String field, byte[] nonce) throws GeneralSecurityException {
    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(mode, encryptionKey, new GCMParameterSpec(TAG_BITS, nonce));
    cipher.updateAAD(("rbac:" + field + ":" + version).getBytes(StandardCharsets.UTF_8));
    return cipher;
  }

  /** 环境中的密钥使用 32 字节 Base64，拒绝空值和错误长度。 */
  private static byte[] decodeKey(String value) {
    final byte[] decoded;
    try {
      decoded = Base64.getDecoder().decode(value);
    } catch (IllegalArgumentException failure) {
      throw configurationError();
    }
    if (decoded.length != 32) throw configurationError();
    return decoded;
  }

  /** 启动错误只指出配置项，无需输出原始值。 */
  private static IllegalStateException configurationError() {
    return new IllegalStateException(
        "必须设置 RBAC_PROTECTION_VERSION 和两把独立的 32 字节 Base64 密钥 "
            + "RBAC_PROTECTION_AES_KEY、RBAC_PROTECTION_HMAC_KEY");
  }

  /** 向日志与接口提供策略无关的拒绝原因。 */
  private static PersonnelDataException invalidData() {
    return new PersonnelDataException();
  }
}
