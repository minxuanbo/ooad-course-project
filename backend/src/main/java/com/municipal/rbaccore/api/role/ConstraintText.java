package com.municipal.rbaccore.api.role;

import com.municipal.rbaccore.api.role.vo.RoleConstraintVO;
import com.municipal.rbaccore.service.port.error.ConstraintConflict;
import com.municipal.rbaccore.service.port.role.ConstraintMembershipGateway.Names;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Definition;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Relation;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** 把已判定的配置事实翻译成列表说明和冲突提示，不负责决定授权是否通过。 */
public record ConstraintText(Definition rule, Names names) {
  /** 一种规则的列表说明与修正建议；扩展类型有通用提示，授权判定仍由注册处理器完成。 */
  private record Wording(
      Function<ConstraintText, String> description,
      BiFunction<ConstraintText, Selection, String> suggestion) {}

  /** 仅输出违反规则的成员及尚缺的必需成员。 */
  private record Selection(List<Long> present, List<Long> missing) {}

  /** 对外只需业务说明和当前表单能定位的成员编号。 */
  public record Feedback(String message, RoleConstraintVO.Conflict details) {}

  private static final Wording GENERIC = new Wording(
      text -> "涉及" + text.kind() + text.labels(text.rule.memberIds()),
      (text, selection) -> "的" + text.kind() + "配置不符合要求，请检查以下成员：" + text.labels(text.rule.memberIds()) + "。");
  private static final Map<String, Wording> WORDING = Map.of(
      "MUTEX", new Wording(
          text -> text.group() + "最多同时拥有 1 个", ConstraintText::mutex),
      "CARDINALITY", new Wording(ConstraintText::limits, ConstraintText::cardinality),
      "COREQUISITE", new Wording(
          text -> "拥有" + text.labels(text.rule.memberIds())
              + (text.rule.memberIds().size() > 1 ? "中的任一项" : "")
              + "，必须同时拥有" + text.labels(text.rule.requiredIds()),
          ConstraintText::corequisite));

  /** 回显本条规则的所有成员，编辑时翻页不丢失已选名称。 */
  public Map<Long, String> memberLabels() {
    return Stream.concat(rule.memberIds().stream(), rule.requiredIds().stream())
        .collect(Collectors.toUnmodifiableMap(Function.identity(), this::memberName));
  }

  /** 角色在规则目录内回显。员工和部门名称由有相应读取权限的目录提供。 */
  public Map<Long, String> scopeLabels() {
    if (rule.relation() == Relation.USER_ROLE) {
      return Map.of();
    }
    return rule.scopeIds().stream()
        .collect(Collectors.toUnmodifiableMap(Function.identity(), names.roles()::get));
  }

  /** 列表展示真实规则内容，不依赖管理员自拟的规则名称。 */
  public String description() {
    return WORDING.getOrDefault(rule.type(), GENERIC).description().apply(this);
  }

  /** 读取发生冲突的事务快照，标记成员、缺项和可操作的直接角色。 */
  public Feedback feedback(ConstraintConflict conflict) {
    Set<Long> configured = conflict.getSources().values().stream()
        .flatMap(Collection::stream).collect(Collectors.toSet());
    Selection selection = new Selection(
        rule.memberIds().stream().filter(configured::contains).toList(),
        rule.requiredIds().stream().filter(id -> !configured.contains(id)).toList());
    Set<Long> highlights = new LinkedHashSet<>(selection.present());
    highlights.addAll(selection.missing());
    String reason = WORDING.getOrDefault(rule.type(), GENERIC).suggestion().apply(this, selection);
    String message = subject(conflict.getSubject()) + reason
        + inheritance(conflict, selection.present(), highlights) + "\n违反规则「" + rule.name() + "」。";
    return new Feedback(message, new RoleConstraintVO.Conflict(rule.relation(), List.copyOf(highlights)));
  }

  /** 不展示数据库编号，也不在人员授权以外的操作中泄露员工资料。 */
  private String subject(Long id) {
    if (rule.relation() == Relation.ROLE_PERMISSION) return "角色「" + names.roles().get(id) + "」";
    return names.employee() == null ? "一名员工" : "员工「" + names.employee() + "」";
  }

  /** 员工角色的来源是直接授予的角色，角色权限的来源是声明权限的父角色。 */
  private String inheritance(ConstraintConflict conflict, List<Long> present, Set<Long> highlights) {
    List<String> explanations = new ArrayList<>();
    for (Long member : present) {
      Long direct = rule.relation() == Relation.USER_ROLE ? member : conflict.getSubject();
      List<Long> sources = conflict.getSources().entrySet().stream()
          .filter(entry -> !entry.getKey().equals(direct) && entry.getValue().contains(member))
          .map(Map.Entry::getKey).sorted().toList();
      if (sources.isEmpty()) continue;
      if (rule.relation() == Relation.USER_ROLE) highlights.addAll(sources);
      String roles = sources.stream().map(id -> "「" + names.roles().get(id) + "」")
          .collect(Collectors.joining("、"));
      explanations.add("「" + memberName(member) + "」继承自" + roles);
    }
    if (explanations.isEmpty()) return "";
    return "\n" + String.join("；", explanations) + "。如需移除继承项，请调整来源角色或继承关系。";
  }

  /** 互斥组必须只保留一项或全部移除。 */
  private String mutex(Selection selection) {
    return "不能同时拥有" + kind() + labels(selection.present()) + "。请至少取消 "
        + (selection.present().size() - 1) + " 个" + kind() + "后重新保存。";
  }

  /** 解释下限只在组内至少持有一个成员时生效。 */
  private String limits() {
    String maximum = "最多拥有 " + rule.maximum() + " 个";
    return group() + (rule.minimum() == null || rule.minimum() <= 1
        ? maximum : "可不选，选择后至少拥有 " + rule.minimum() + " 个，" + maximum);
  }

  /** 指明当前数量与需要补选或取消的数量。 */
  private String cardinality(Selection selection) {
    int count = selection.present().size();
    if (count > rule.maximum()) {
      return "在" + group() + "最多只能拥有 " + rule.maximum() + " 个，当前有 " + count
          + " 个。请至少取消 " + (count - rule.maximum()) + " 个后重新保存。";
    }
    return "在" + group() + "选择后至少要拥有 " + rule.minimum() + " 个，当前有 " + count
        + " 个。请至少补选 " + (rule.minimum() - count) + " 个，或取消该组全部" + kind() + "。";
  }

  /** 共现只报告已经触发的成员和仍然缺少的必需成员。 */
  private String corequisite(Selection selection) {
    return "拥有" + kind() + labels(selection.present()) + "时，必须同时拥有"
        + labels(rule.requiredIds()) + "。当前缺少" + labels(selection.missing())
        + "，请补选缺少的" + kind() + "或取消" + labels(selection.present()) + "。";
  }

  /** 提示中明确成员所在的关系，避免编号重叠时误读。 */
  private String kind() {
    return rule.relation() == Relation.USER_ROLE ? "角色" : "权限";
  }

  /** 组内各项以相同方式呈现，方便核对同名的跨应用权限。 */
  private String group() {
    return kind() + labels(rule.memberIds()) + "中";
  }

  /** 用直角引号区分成员名称与提示内容。 */
  private String labels(List<Long> ids) {
    return ids.stream().map(id -> "「" + memberName(id) + "」").collect(Collectors.joining("、"));
  }

  /** 按关系选择独立名称空间。 */
  private String memberName(Long id) {
    return (rule.relation() == Relation.USER_ROLE ? names.roles() : names.permissions()).get(id);
  }
}
