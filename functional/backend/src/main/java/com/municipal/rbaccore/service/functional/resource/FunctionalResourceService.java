package com.municipal.rbaccore.service.functional.resource;

import com.municipal.rbaccore.service.functional.core.PermissionTree;
import com.municipal.rbaccore.service.functional.core.ApplicationUpdate;
import com.municipal.rbaccore.service.functional.core.MenuMapping;
import cn.edu.xmu.clonefactory.util.CloneFactory;
import com.municipal.rbaccore.infrastructure.persistence.ApplicationSystemSpecifications;
import com.municipal.rbaccore.infrastructure.persistence.entity.ApiResourceEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.ApplicationProfileEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.ApplicationSystemEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.PermissionEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.ApiResourceJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.ApplicationProfileJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.ApplicationSystemJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.PermissionJpaRepository;
import com.municipal.rbaccore.service.functional.core.DeletionDecision;
import com.municipal.rbaccore.service.functional.core.ApplicationConfigurationDecision;
import com.municipal.rbaccore.service.functional.core.PermissionAssignments;
import com.municipal.rbaccore.service.functional.configuration.FunctionalApplicationConfigurationService;
import com.municipal.rbaccore.service.functional.security.FunctionalGlobalManagementAccess;
import com.municipal.rbaccore.service.functional.security.FunctionalPersonnelAuthority;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.identity.ApplicationPermissionCatalog;
import com.municipal.rbaccore.service.port.configuration.ApplicationConfigurationPlan;
import com.municipal.rbaccore.service.port.resource.ApiPageResult;
import com.municipal.rbaccore.service.port.resource.ApiQuery;
import com.municipal.rbaccore.service.port.resource.ApiResult;
import com.municipal.rbaccore.service.port.resource.CreateSystemCommand;
import com.municipal.rbaccore.service.port.resource.PermissionApisResult;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import com.municipal.rbaccore.service.port.resource.ReplacePermissionApisCommand;
import com.municipal.rbaccore.service.port.resource.ResourcePermissionResult;
import com.municipal.rbaccore.service.port.resource.ResourceUseCase;
import com.municipal.rbaccore.service.port.resource.SystemPageResult;
import com.municipal.rbaccore.service.port.resource.SystemQuery;
import com.municipal.rbaccore.service.port.resource.SystemResult;
import com.municipal.rbaccore.service.port.resource.UpdateApiCommand;
import com.municipal.rbaccore.service.port.resource.UpdatePermissionCommand;
import com.municipal.rbaccore.service.port.resource.UpdateSystemCommand;
import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.port.security.IdentityTokenStore;
import com.municipal.rbaccore.service.port.security.ManagedApplications;
import com.municipal.rbaccore.service.port.security.ManagementAuthorization;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import java.util.*;
import java.util.function.Function;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 登记应用资源的查询与维护，范围、树规则和完整K在服务事务内完成。 */
@Service
@RequiredArgsConstructor
@Transactional
public class FunctionalResourceService implements ResourceUseCase {
  private final IdentityTokenStore tokens;
  private final ManagedApplications applications;
  private final ApplicationProfileJpaRepository profiles;
  private final ApplicationSystemJpaRepository systems;
  private final PermissionJpaRepository permissions;
  private final ApiResourceJpaRepository apis;
  private final ManagementAuthorization authorization;
  private final ApplicationPermissionCatalog catalog;
  private final FunctionalGlobalManagementAccess access;
  private final FunctionalPersonnelAuthority authority;
  private final FunctionalApplicationConfigurationService configurations;

  /** 使用同一数据库谓词完成筛选、计数和分页，越末页保留真实总数。 */
  @Override
  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public SystemPageResult searchSystems(String header, SystemQuery query) {
    access.require(header);
    Specification<ApplicationSystemEntity> filter =
        ApplicationSystemSpecifications.matching(query.getQ(), query.getEnabled());
    long total = systems.count(filter);
    List<SystemResult> items =
        (long) query.getPage() * query.getSize() >= total
            ? List.of()
            : systems
                .findAll(filter, PageRequest.of(query.getPage(), query.getSize(), Sort.by("id")))
                .getContent()
                .stream()
                .map(this::systemResult)
                .toList();
    return new SystemPageResult(withEntries(items), total, query.getPage(), query.getSize());
  }

  /** 在根锁内一次写入应用、独立登录权限和入口，不赋予角色。 */
  @Override
  public SystemResult createSystem(String header, CreateSystemCommand command) {
    return writeAsActor(
        header,
        actor -> {
          if (authority.level(actor) != 5) throw BusinessException.scopeDenied();
          if (!authorization.allows(actor.id(), "PATCH", "/api/systems/{id}"))
            throw BusinessException.forbidden();
          ApplicationSystemEntity system =
              new ApplicationSystemEntity(command.getCode(), command.getName());
          try {
            systems.saveAndFlush(system);
          } catch (DataIntegrityViolationException exception) {
            throw new BusinessException(409, "APPLICATION_CODE_CONFLICT", "应用编码已经登记");
          }
          ApplicationConfigurationPlan.Permission login = ApplicationConfigurationDecision.initialLogin();
          permissions.save(new PermissionEntity(
              system, login.code(), login.name(), PermissionType.valueOf(login.type())));
          profiles.saveAndFlush(new ApplicationProfileEntity(
              system, ApplicationConfigurationDecision.address(command.getEntryUrl()), login.code()));
          return withEntries(List.of(systemResult(system))).getFirst();
        });
  }

  /** 外部应用的地址同时决定允许调用身份接口的来源，沿用五级管理员保护。 */
  @Override
  public SystemResult patchSystem(String header, Long id, UpdateSystemCommand command) {
    return writeAsActor(
        header,
        actor -> {
          ApplicationSystemEntity system = selectSystem(id);
          ApplicationUpdate plan = ApplicationUpdate.plan(
              system.getCode(), command.getEnabled(), command.getEntryUrl());
          if (plan.requiresAdministrator() && authority.level(actor) != 5) {
            throw BusinessException.scopeDenied();
          }
          if (plan.verifyConfiguration()) configurations.requireReady(system);
          if (plan.invalidEntry()) throw BusinessException.bad("INVALID_ARGUMENT", "本系统无需配置外部入口");
          if (command.getEntryUrl() != null) {
            ApplicationProfileEntity profile = profiles.findById(id).orElseThrow(
                () -> BusinessException.bad("APPLICATION_CONFIGURATION_INVALID", "应用缺少登录资格，无法设置入口。"));
            profile.changeEntry(ApplicationConfigurationDecision.address(command.getEntryUrl()));
          }
          CloneFactory.copyNotNull(system, command);
          if (command.getEnabled() != null) system.setEnabled(command.getEnabled());
          system.setName(system.getName().trim());
          return withEntries(List.of(systemResult(systems.saveAndFlush(system)))).getFirst();
        });
  }

  /** 资源维护入口同样不能把外部登录资格改为普通菜单或业务权限。 */
  private void requireEditable(PermissionEntity permission) {
    String system = permission.getSystem().getCode();
    if (!RbacCatalog.SYSTEM_CODE.equals(system)
        && catalog.loginPermission(system).filter(permission.getCode()::equals).isPresent())
      throw BusinessException.bad("INVALID_ARGUMENT", "登录资格已固定，不能修改或设置上下级。");
  }

  /** 一次查询本页入口，保持目录顺序。 */
  private List<SystemResult> withEntries(List<SystemResult> rows) {
    Map<Long, String> entries = catalog.entryUrls(rows.stream().map(SystemResult::getId).toList());
    rows.forEach(row -> row.setEntryUrl(entries.get(row.getId())));
    return rows;
  }

  /** 停用保留配置、授权及历史数据，启用前重新检查保存的配置。 */
  @Override
  public SystemResult removeSystem(String header, Long id) {
    UpdateSystemCommand command = new UpdateSystemCommand();
    command.setEnabled(false);
    return patchSystem(header, id, command);
  }

  /** 真实处理器复制目录字段，primitive启停值显式映射。 */
  private SystemResult systemResult(ApplicationSystemEntity system) {
    SystemResult result = CloneFactory.copy(new SystemResult(), system);
    result.setEnabled(system.isEnabled());
    return result;
  }

  /** 枚举已登记应用；目录查询本身仍须实际API和共同根。 */
  public List<SystemResult> systems(String header) {
    access.require(header);
    currentSystem();
    return withEntries(systems.findByCodeInOrderByIdAsc(applications.codes()).stream()
        .map(this::systemResult)
        .toList());
  }

  /** 同一事务快照读取树及登录配置，按稳定ID组装并保留停用节点。 */
  @Override
  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public List<ResourcePermissionResult> tree(String header, Long systemId) {
    access.require(header);
    ApplicationSystemEntity system = selectSystem(systemId);
    String loginCode = catalog.loginCodeFor(system.getCode()).orElse(null);
    Map<Long, ResourcePermissionResult> indexed = new LinkedHashMap<>();
    for (PermissionEntity permission : permissions.findBySystemIdOrderByIdAsc(system.getId())) {
      ResourcePermissionResult result = permissionResult(permission);
      result.setLogin(permission.getCode().equals(loginCode));
      result.setIncludedInMenu(
          RbacCatalog.SYSTEM_CODE.equals(system.getCode()) && includedInMenu(permission));
      result.setChildren(new ArrayList<>());
      indexed.put(permission.getId(), result);
    }
    List<ResourcePermissionResult> roots = new ArrayList<>();
    for (ResourcePermissionResult node : indexed.values()) {
      if (node.getParentId() == null) roots.add(node);
      else {
        ResourcePermissionResult parent = indexed.get(node.getParentId());
        if (parent == null) throw new BusinessException(409, "DATA_CONFLICT", "权限树父级不在当前系统");
        parent.getChildren().add(node);
      }
    }
    return roots;
  }

  /** 基础读取只有被启用的对应菜单完整映射时，才从新增选权候选中收起。 */
  private boolean includedInMenu(PermissionEntity permission) {
    PermissionEntity parent = permission.getParent();
    if (parent == null || !MenuMapping.candidate(parent.getType(), parent.isEnabled(), parent.getCode(),
        permission.getType(), permission.getCode())) {
      return false;
    }
    List<MenuMapping.Api> mappings = permission.getApis().stream()
        .map(api -> new MenuMapping.Api(api.getId(), api.getHttpMethod())).toList();
    Set<Long> menu = new HashSet<>();
    if (!mappings.isEmpty()) parent.getApis().forEach(api -> menu.add(api.getId()));
    return MenuMapping.covers(menu, mappings);
  }

  /** 同一个系统及搜索谓词负责范围、分页和总数，极大越末页不进入JPA偏移转换。 */
  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public ApiPageResult apis(String header, ApiQuery query) {
    access.require(header);
    ApplicationSystemEntity system = selectSystem(query.getSystemId());
    String search = query.getQ() == null ? "" : query.getQ().toLowerCase(Locale.ROOT);
    String pattern =
        "%" + search.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    Specification<ApiResourceEntity> filter =
        (root, criteria, builder) ->
            builder.and(
                builder.equal(root.get("system").get("id"), system.getId()),
                builder.or(
                    builder.like(builder.lower(root.get("httpMethod")), pattern, '\\'),
                    builder.like(builder.lower(root.get("pathTemplate")), pattern, '\\')));
    long total = apis.count(filter);
    if ((long) query.getPage() * query.getSize() >= total) {
      return new ApiPageResult(List.of(), total, query.getPage(), query.getSize());
    }
    Page<ApiResourceEntity> page =
        apis.findAll(filter, PageRequest.of(query.getPage(), query.getSize(), Sort.by("id")));
    return new ApiPageResult(
        page.getContent().stream().map(this::apiResult).toList(),
        total,
        query.getPage(),
        query.getSize());
  }

  /** 已保存映射独立于候选列表，完整返回停用API和稳定顺序。 */
  public PermissionApisResult mapping(String header, Long permissionId) {
    access.require(header);
    return mappingResult(permission(permissionId));
  }

  /** MVC解析输入前先检查合法目标的系统范围；实际写事务拿锁后仍完整复核。 */
  public void checkPermissionTarget(String header, Long id) {
    access.require(header);

    permission(id);
  }

  /** 直接API目标的全局及系统范围先于请求体校验，不接受前端授权结论。 */
  public void checkApiTarget(String header, Long id) {
    access.require(header);
    api(id);
  }

  /** 系统目录范围检查不泄漏外系统存在性，后续参数校验仍留在API层。 */
  public void checkSystemTarget(String header, Long id) {
    access.require(header);
    selectSystem(id);
  }

  /** 先校验整组关联，再整体替换；无变化不重复插入，停用API允许保存但不贡献授权。 */
  public PermissionApisResult replaceMapping(
      String header, Long permissionId, ReplacePermissionApisCommand command) {
    return write(
        header,
        () -> {
          PermissionEntity permission = permission(permissionId);
          requireEditable(permission);
          List<ApiResourceEntity> selected = apis.findAllById(command.getIds());
          Map<Long, Long> owners = selected.stream().collect(java.util.stream.Collectors.toMap(
              ApiResourceEntity::getId, api -> api.getSystem().getId()));
          Set<Long> wanted = PermissionAssignments.mapping(
              permission.getSystem().getId(), command.getIds(), owners)
              .orElseThrow(() -> BusinessException.bad("INVALID_ARGUMENT", "API不存在或不属于当前系统"));
          for (ApiResourceEntity current : List.copyOf(permission.getApis())) {
            if (!wanted.contains(current.getId())) permission.unmapApi(current);
          }
          for (ApiResourceEntity api : selected) permission.mapApi(api);
          permissions.saveAndFlush(permission);
          return mappingResult(permission);
        });
  }

  /** 不支持系统/编码/名称编辑，显式父级null与缺省保持不同含义。 */
  public ResourcePermissionResult patchPermission(
      String header, Long id, UpdatePermissionCommand command) {
    return write(
        header,
        () -> {
          PermissionEntity permission = permission(id);
          requireEditable(permission);
          PermissionEntity parent = null;
          if (Boolean.TRUE.equals(command.getParentIdPresent()) && command.getParentId() != null) {
            parent =
                permissions
                    .findById(command.getParentId())
                    .orElseThrow(() -> BusinessException.bad("INVALID_ARGUMENT", "父权限不存在"));
            requireEditable(parent);
          }
          requirePlacement(permission, command.getType(), parent);
          if (command.getType() != null) permission.changeType(command.getType());
          if (Boolean.TRUE.equals(command.getParentIdPresent())) permission.moveTo(parent);
          if (command.getEnabled() != null) permission.setEnabled(command.getEnabled());
          permissions.saveAndFlush(permission);
          return permissionResult(permission);
        });
  }

  /** 只在改成非菜单时读取子项。按核心判定逐步读取父链，遇到环即停止。 */
  private void requirePlacement(PermissionEntity target, PermissionType type, PermissionEntity parent) {
    Long system = target.getSystem().getId();
    PermissionTree.Parent proposed = parent == null ? null
        : new PermissionTree.Parent(parent.getSystem().getId(), parent.getType());
    boolean children = type != null && type != PermissionType.MENU
        && (proposed == null || system.equals(proposed.system())) && !target.getChildren().isEmpty();
    PermissionTree.validate(system, type, children, proposed).ifPresent(problem -> {
      throw BusinessException.bad("INVALID_ARGUMENT", problem == PermissionTree.Problem.SYSTEM
          ? "父子权限必须属于同一系统" : "权限父级或类型违反树约束");
    });
    Set<Long> visited = new HashSet<>();
    for (PermissionEntity node = parent; node != null; node = node.getParent()) {
      if (!PermissionTree.canVisit(target.getId(), visited, node.getId())) {
        throw BusinessException.bad("INVALID_ARGUMENT", "权限父级或类型违反树约束");
      }
      visited.add(node.getId());
    }
  }

  /** API启停保留所有引用，修改后按同用户完整K验证恢复维护能力。 */
  public ApiResult patchApi(String header, Long id, UpdateApiCommand command) {
    return write(
        header,
        () -> {
          ApiResourceEntity api = api(id);
          CloneFactory.copyNotNull(api, command);
          apis.save(api);
          return apiResult(api);
        });
  }

  /** 所有资源写入共用根锁；拿锁后再读身份/授权，数据库错误在实际保存边界翻译。 */
  private <T> T write(String header, Supplier<T> change) {
    return writeAsActor(header, actor -> change.get());
  }

  /** 复用锁后身份执行状态规则，资源写冲突保持统一语义。 */
  private <T> T writeAsActor(String header, Function<CurrentIdentity, T> change) {
    try {
      return access.writeAsActor(header, change);
    } catch (DataAccessException | TransactionException exception) {
      throw new BusinessException(409, "DATA_CONFLICT", "资源保存冲突，请刷新后重试");
    }
  }

  /** 选择已登记应用，未知编号按范围拒绝。 */
  private ApplicationSystemEntity selectSystem(Long requested) {
    if (requested == null) return currentSystem();
    return systems
        .findById(requested)
        .filter(system -> applications.codes().contains(system.getCode()))
        .orElseThrow(BusinessException::scopeDenied);
  }

  /** 稳定code仅定位系统，不能用固定主键或角色名称替代授权。 */
  private ApplicationSystemEntity currentSystem() {
    return systems
        .findByCode(RbacCatalog.SYSTEM_CODE)
        .orElseThrow(FunctionalResourceService::notFound);
  }

  /** 直接目标的系统边界先于关联输入校验；未知范围内目标404。 */
  private PermissionEntity permission(Long id) {
    PermissionEntity permission =
        permissions.findById(id).orElseThrow(FunctionalResourceService::notFound);
    selectSystem(permission.getSystem().getId());
    return permission;
  }

  /** API直接目标与权限目标共用同一系统范围语义。 */
  private ApiResourceEntity api(Long id) {
    ApiResourceEntity api = apis.findById(id).orElseThrow(FunctionalResourceService::notFound);
    selectSystem(api.getSystem().getId());
    return api;
  }

  /** 同名字段由课程映射器复制，关系及primitive布尔值显式转换。 */
  private ResourcePermissionResult permissionResult(PermissionEntity permission) {
    ResourcePermissionResult result = CloneFactory.copy(new ResourcePermissionResult(), permission);
    result.setSystemId(permission.getSystem().getId());
    result.setParentId(permission.getParent() == null ? null : permission.getParent().getId());
    result.setEnabled(permission.isEnabled());
    return result;
  }

  /** 实体字段命名与已评审HTTP契约不同，方法/模板明确转换。 */
  private ApiResult apiResult(ApiResourceEntity api) {
    ApiResult result = CloneFactory.copy(new ApiResult(), api);
    result.setSystemId(api.getSystem().getId());
    result.setMethod(api.getHttpMethod());
    result.setPath(api.getPathTemplate());
    result.setEnabled(api.isEnabled());
    return result;
  }

  /** 映射按API主键排序，ids与items始终表达同一个完整集合。 */
  private PermissionApisResult mappingResult(PermissionEntity permission) {
    List<ApiResourceEntity> selected =
        permission.getApis().stream()
            .sorted(Comparator.comparing(ApiResourceEntity::getId))
            .toList();
    return new PermissionApisResult(
        selected.stream().map(ApiResourceEntity::getId).toList(),
        selected.stream().map(this::apiResult).toList());
  }

  /** 未知目标不泄漏表名或内部异常。 */
  private static BusinessException notFound() {
    return new BusinessException(404, "RESOURCE_NOT_FOUND", "资源不存在");
  }

  /** 根锁内读取配置及引用，删除成功提交后撤销同一受众的旧会话。 */
  @Override
  public void deleteRegistration(String header, Long id) {
    writeAsActor(header, actor -> {
      if (authority.level(actor) != 5) throw BusinessException.scopeDenied();
      ApplicationSystemEntity target = selectSystem(id);
      ApplicationSystemJpaRepository.Registration current = systems.registration(id);
      DeletionDecision.application(new DeletionDecision.Registration(
          target.getCode(), current.getPresetCount(), current.getApiCount(),
          current.getPermissionCount(), current.getLoginCount(), current.getGrantCount(),
          current.getRuleCount(), current.getMappingCount())).ifPresent(reason -> {
            throw new BusinessException(409, reason.code(), reason.message());
          });
      systems.deleteRegistration(id);
      tokens.revokeApplicationAfterCommit(target.getCode());
      return null;
    });
  }
}
