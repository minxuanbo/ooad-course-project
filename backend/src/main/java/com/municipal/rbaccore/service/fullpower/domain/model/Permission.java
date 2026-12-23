package com.municipal.rbaccore.service.fullpower.domain.model;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.Getter;
import lombok.experimental.Accessors;

/** 权限实例维护树位置、启停和当前资源映射，跨应用关联只允许在旧事实中出现。 */
@Getter
@Accessors(fluent = true)
public final class Permission {
  private final Long id;
  private final ApplicationSystem system;
  private Long parentId;
  private final String code;
  private final String name;
  private Type type;
  private boolean enabled;
  private Set<ApiResource> apis;
  private Set<ApiResource> legacyForeignApis;

  /** 本系统定义菜单、按钮及必须映射真实API的权限类型。 */
  public enum Type {
    MENU,
    BUTTON,
    API;

    /** 接口型权限必须有映射，菜单与按钮可以独立使用。 */
    public boolean acceptsMapping(boolean mapped) {
      return this != API || mapped;
    }
  }

  /** 持久化身份与协议字段分离。 */
  public record Key(Long value) {}

  /** 批量解析权限，保留所有停用项目供写入校验。 */
  public record Selection(List<Long> ids) {
    /** 保留原始选择的数量，以便聚合检查重复标识。 */
    public Selection {
      ids = List.copyOf(ids);
    }
  }

  /** 建立只有本应用映射的权限状态。 */
  public Permission(
      Long id,
      ApplicationSystem system,
      Long parentId,
      String code,
      String name,
      Type type,
      boolean enabled,
      Set<ApiResource> apis) {
    this(id, system, parentId, code, name, type, enabled, apis, Set.of());
  }

  /** 当前映射和历史异常事实分别保存，二者的应用归属不能混用。 */
  public Permission(
      Long id, ApplicationSystem system, Long parentId, String code, String name, Type type,
      boolean enabled, Set<ApiResource> apis, Set<ApiResource> legacyForeignApis) {
    this.id = id;
    this.system = system;
    this.parentId = parentId;
    this.code = code;
    this.name = name;
    this.type = type;
    this.enabled = enabled;
    if (apis.stream().anyMatch(api -> !belongsHere(api))
        || legacyForeignApis.stream().anyMatch(this::belongsHere)) {
      throw invalidMapping();
    }
    this.apis = Set.copyOf(apis);
    this.legacyForeignApis = Set.copyOf(legacyForeignApis);
  }

  /** 从数据库恢复实际配置，分开记录历史跨应用关联，便于拒绝授权与回读修复。 */
  public static Permission restore(
      Long id,
      ApplicationSystem system,
      Long parentId,
      String code,
      String name,
      Type type,
      boolean enabled,
      Set<ApiResource> configuredApis) {
    Map<Boolean, Set<ApiResource>> mappings =
        configuredApis.stream()
            .collect(
                Collectors.partitioningBy(
                    api -> api.system().id().equals(system.id()), Collectors.toUnmodifiableSet()));
    return new Permission(
        id, system, parentId, code, name, type, enabled, mappings.get(true), mappings.get(false));
  }

  /** 当前配置是否登记了至少一条直接映射。 */
  public boolean hasConfiguredApis() {
    return !apis.isEmpty() || !legacyForeignApis.isEmpty();
  }

  /** 管理端可读取当前库中登记的完整关系，包括待修复的旧关联。 */
  public Stream<ApiResource> configuredApis() {
    return Stream.concat(apis.stream(), legacyForeignApis.stream());
  }

  /** 外部短码要求整个配置有效；历史跨应用关联会使该权限拒绝导出。 */
  public boolean exportable() {
    return enabled
        && system.enabled()

        && legacyForeignApis.isEmpty()
        && type.acceptsMapping(!apis.isEmpty())
        && apis.stream().allMatch(api -> api.enabled() && api.system().enabled());
  }

  /** 同属启用 RBAC 的直接映射才产生实际管理路由。 */
  public Stream<ApiResource.Route> managementRoutes() {
    if (!enabled || !system.isRbac() || !system.enabled()) {
      return Stream.empty();
    }
    // 构造和替换映射时已经核验归属，历史跨应用关联不参与路由。
    return apis.stream()
        .filter(api -> api.enabled() && api.system().enabled())
        .map(ApiResource::route);
  }

  /** 只接受完整解析的请求集，允许清空或保存已停用的同应用 API。 */
  public Permission replaceApis(Set<ApiResource> selected, Collection<ApiResource.Key> requested) {
    Set<ApiResource.Key> resolved =
        selected.stream().map(api -> new ApiResource.Key(api.id())).collect(Collectors.toSet());
    if (resolved.size() != selected.size()
        || resolved.size() != requested.size()
        || !resolved.equals(Set.copyOf(requested))
        || selected.stream().anyMatch(api -> !belongsHere(api))) {
      throw invalidMapping();
    }
    apis = Set.copyOf(selected);
    legacyForeignApis = Set.of();
    return this;
  }

  /** 只展示当前已登记且启用的系统权限。 */
  public boolean activeIn(Set<String> systems) {
    return enabled && system.enabled() && systems.contains(system.code());
  }

  /** 已登记的外部应用可停用后预配置；RBAC 自身须保持启用。 */
  public boolean selectableIn(Set<String> registeredSystems) {
    return enabled
        && registeredSystems.contains(system.code())
        && (system.enabled() || !system.isRbac());
  }

  /** 树位置和类型必须在当前目录中一并通过校验，状态修改保留已有映射。 */
  public Permission reviseNode(PermissionTree tree, Long parent, Type newType, Boolean active) {
    Type resultType = newType == null ? type : newType;
    tree.checkPlacement(this, parent, resultType);
    parentId = parent;
    type = resultType;
    return changeAvailability(active);
  }

  /** 只改变运行可用性，无需重新解释既有父级或目录类型。 */
  public Permission changeAvailability(Boolean active) {
    if (active != null) enabled = active;
    return this;
  }

  /** 所有直接映射必须和此权限属于同一应用。 */
  private boolean belongsHere(ApiResource api) {
    return api.system().id().equals(system.id());
  }

  /** 读取与写入的应用归属冲突共用同一领域原因。 */
  private DomainRuleViolation invalidMapping() {
    return new DomainRuleViolation(DomainRuleViolation.Rule.INVALID_MAPPING, "API不存在或不属于当前系统");
  }

  /** 身份独立于可变的树位置和API映射。 */
  @Override
  public boolean equals(Object other) {
    return this == other || other instanceof Permission permission && id != null && id.equals(permission.id);
  }

  /** 变更映射不能改变聚合在角色集合中的身份。 */
  @Override
  public int hashCode() {
    return id == null ? System.identityHashCode(this) : id.hashCode();
  }
}
