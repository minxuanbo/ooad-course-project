package com.municipal.rbaccore.api.resource.dto;

import java.net.URI;

/** 入口只允许具有主机名的 HTTP(S) 地址，避免在链接中存储口令或片段。 */
public final class ApplicationAddress {
  private ApplicationAddress() {}

  /** 省略或留空表示无需入口，接受显式的有效端口。 */
  public static boolean valid(String entryUrl) {
    if (entryUrl == null || entryUrl.isBlank()) return true;
    try {
      URI uri = URI.create(entryUrl);
      return ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
          && uri.getHost() != null
          && uri.getPort() != 0 && uri.getPort() <= 65535
          && uri.getUserInfo() == null
          && uri.getFragment() == null;
    } catch (IllegalArgumentException exception) {
      return false;
    }
  }
}
