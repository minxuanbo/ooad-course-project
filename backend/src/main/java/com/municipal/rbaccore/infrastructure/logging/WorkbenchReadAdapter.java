package com.municipal.rbaccore.infrastructure.logging;

import static org.springframework.data.mongodb.core.aggregation.Aggregation.*;
import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

import com.municipal.rbaccore.infrastructure.persistence.entity.ApplicationProfileEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.ApplicationSystemEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.ApplicationProfileJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.ApplicationSystemJpaRepository;
import com.municipal.rbaccore.service.port.auth.WorkbenchGateway;
import com.municipal.rbaccore.service.port.auth.WorkbenchQuery;
import com.municipal.rbaccore.service.port.auth.WorkbenchResult;
import com.municipal.rbaccore.service.port.auth.WorkbenchResult.Entry;
import com.municipal.rbaccore.service.port.auth.WorkbenchResult.Previous;
import com.municipal.rbaccore.service.port.auth.WorkbenchResult.Visit;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import com.mongodb.MongoException;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.stereotype.Component;

/** 工作台读模型只批量取当前页和最近应用的地址，不逐个查询外部系统。 */
@Component
@RequiredArgsConstructor
public class WorkbenchReadAdapter implements WorkbenchGateway {
  private final ApplicationSystemJpaRepository systems;
  private final ApplicationProfileJpaRepository profiles;
  private final MongoAuditStore store;

  /** 管理准入已由当前策略重新验证，外部应用必须命中明确登记的登录权限。 */
  @Override
  public WorkbenchResult read(Long userId, String position, Set<Long> permissionIds, WorkbenchQuery query) {
    Set<String> codes = new HashSet<>(systems.admittedApplications(permissionIds));
    codes.add(RbacCatalog.SYSTEM_CODE);
    Page<ApplicationSystemEntity> page = systems.workbenchPage(
        codes, query.q() == null ? "" : query.q().strip(), PageRequest.of(query.page(), query.size()));
    History history = history(userId, codes);
    Map<String, ApplicationSystemEntity> entries = page.stream()
        .collect(Collectors.toMap(ApplicationSystemEntity::getCode, Function.identity()));
    Set<String> missing = history.visits().stream().map(LastVisit::code)
        .filter(code -> !entries.containsKey(code)).collect(Collectors.toSet());
    if (!missing.isEmpty()) {
      systems.findByCodeInOrderByIdAsc(missing).forEach(system -> entries.put(system.getCode(), system));
    }
    Map<Long, String> urls = new HashMap<>();
    if (!entries.isEmpty()) {
      List<Long> ids = entries.values().stream().map(ApplicationSystemEntity::getId).toList();
      for (ApplicationProfileEntity profile : profiles.findAllById(ids)) {
        urls.put(profile.getSystemId(), profile.getEntryUrl());
      }
    }
    List<Entry> applications = page.stream()
        .map(system -> new Entry(system.getCode(), system.getName(), urls.get(system.getId()))).toList();
    List<Visit> recent = history.visits().stream().map(visit -> {
      ApplicationSystemEntity system = entries.get(visit.code());
      return new Visit(visit.code(), system.getName(), urls.get(system.getId()), visit.time());
    }).toList();
    return new WorkbenchResult(position, applications, page.getTotalElements(), query.page(),
        query.size(), recent, history.previous(), history.available());
  }

  /** 先限定本人成功事件与仍可访问的应用，再按应用去重并取最近五项。 */
  private History history(Long userId, Set<String> codes) {
    try {
      MongoTemplate mongo = store.ready();
      Criteria own = where("user_id").is(userId).and("allowed").is(true)
          .and("event_type").is("LOGIN_SUCCESS").and("app_code").in(codes);
      List<LastVisit> visits = mongo.aggregate(newAggregation(
              match(own), group("app_code").max("occurred_at").as("last"),
              sort(Sort.by(Sort.Order.desc("last"), Sort.Order.asc("_id"))), limit(5)),
              mongo.getCollectionName(AuthorizationLogDocument.class), Document.class)
          .getMappedResults().stream()
          .map(row -> new LastVisit(row.getString("_id"), row.getDate("last").toInstant())).toList();
      List<AuthorizationLogDocument> logins = mongo.find(
          query(where("userId").is(userId).and("allowed").is(true).and("eventType").is("LOGIN_SUCCESS")
              .and("appCode").is(RbacCatalog.SYSTEM_CODE).and("requestPath").is("/api/auth/login"))
              .with(Sort.by(Sort.Direction.DESC, "id")).limit(2), AuthorizationLogDocument.class);
      Previous previous = logins.size() < 2 ? null
          : new Previous(logins.get(1).getOccurredAt(), mask(logins.get(1).getClientIp()));
      return new History(visits, previous, true);
    } catch (DataAccessException | MongoException unavailable) {
      return new History(List.of(), null, false);
    }
  }

  /** 地址仅返回掩码前缀，缺失时不推测来源。 */
  private String mask(String ip) {
    if (ip == null || ip.isBlank()) return null;
    if (ip.contains(":")) return ip.substring(0, ip.indexOf(':')) + ":***";
    String[] parts = ip.split("[.]");
    return parts.length == 4 ? parts[0] + "." + parts[1] + ".*.*" : null;
  }

  /** 审计聚合结果不包含原始地址。 */
  private record LastVisit(String code, Instant time) {}

  /** 区分首次使用和审计暂时不可用。 */
  private record History(List<LastVisit> visits, Previous previous, boolean available) {}
}
