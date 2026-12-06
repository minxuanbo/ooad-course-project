<script setup lang="ts">
import { errorMessage } from './lib/http-error.ts'
import { computed, provide, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { session, api, setToken, notify, canRoute, refreshSession } from './api.ts'
import AppIcon from './components/AppIcon.vue'
import EffectivePermissions from './components/EffectivePermissions.vue'
import { canOpenWorkspace, overviewWorkspace, suspendedWorkspaceKey, workspaceNavigation } from './lib/workspaces.ts'
const route = useRoute(),
  router = useRouter()
const showMyPermissions = ref(false)
const emptyWorkspace = { path: '/', label: '工作台', group: '工作台', icon: 'overview' }
/** 分组只包含最新服务端能力允许的入口，撤权后不留下空分组。 */
const navGroups = computed(() => {
  const visible: { path: string; label: string; group: string; icon: string }[] = workspaceNavigation.filter((item) => canOpenWorkspace(item, canRoute))
  if (!visible.some((item) => item.path === '/'))
    visible.unshift(emptyWorkspace)
  return ['工作台', '组织管理', '权限管理', '安全审计']
    .map((label) => ({ label, items: visible.filter((item) => item.group === label) }))
    .filter((group) => group.items.length)
})
const currentNavigation = computed(() => route.path === '/'
  ? (canOpenWorkspace(overviewWorkspace, canRoute) ? overviewWorkspace : emptyWorkspace)
  : route.meta.workspace)
/** 当前入口失权时卸载已读取的数据，保留可返回工作台的管理外壳。 */
const mayViewWorkspace = computed(() => !route.meta.workspace ||
  canOpenWorkspace(route.meta.workspace, canRoute, session.me?.user))
const workspaceSuspended = computed(() => session.authorizationUnavailable)
provide(suspendedWorkspaceKey, workspaceSuspended)
const workspaceMounted = computed((previous) =>
  workspaceSuspended.value ? previous : mayViewWorkspace.value,
)
const workspaceVisible = computed(() => !workspaceSuspended.value && mayViewWorkspace.value)
const unavailableHeading = ref<HTMLHeadingElement | null>(null)
watch(workspaceVisible, (visible) => {
  if (!visible) unavailableHeading.value?.focus()
}, { flush: 'post' })
const retryingAuthorization = ref(false)
/** 重新确认当前页权限，成功后恢复原工作区或卸载已确认失权的页面。 */
async function retryAuthorization() {
  if (retryingAuthorization.value) return
  retryingAuthorization.value = true
  try {
    await refreshSession()
  } catch (error) {
    if (session.authorizationUnavailable) notify(errorMessage(error))
  } finally {
    retryingAuthorization.value = false
  }
}
const descriptions: Record<string, string> = {
  '/': '查看组织概况，从当前管理范围开始。',
  '/departments': '新增下级、修改名称、删除空部门，按组织范围维护。',
  '/users': '查看人员职位与已授角色，按组织范围调整授权。',
  '/applications': '登记应用，配置完成后启用。',
  '/roles': '维护共享角色，明确每一项可执行能力。',
  '/resources': '连接菜单、按钮与实际受控接口。',
  '/logs': '检索登录与鉴权事件，追踪每一次访问判断。',
}
watch(
  () => session.token,
  (token) => {
    showMyPermissions.value = false
    if (!token) router.replace('/login')
  },
)
/** 退出无论网络结果均清除本机令牌，服务端令牌另受有效期限制。 */
async function logout() {
  try {
    await api('/auth/logout', 'POST')
  } catch (error) {
    notify(errorMessage(error))
  } finally {
    setToken('')
    await router.replace('/login')
  }
}
</script>
<template>
  <RouterView v-if="route.path === '/login'" />
  <div v-else-if="session.me" class="shell">
    <aside class="sidebar">
      <div class="brand">
        <span class="mark app-logo" aria-hidden="true"><i></i><i></i><i></i><i></i></span>
        <div>
          市政权限
          <small>MUNICIPAL ACCESS</small>
        </div>
      </div>
      <nav class="sidebar-nav" aria-label="管理工作区">
        <div v-for="group in navGroups" :key="group.label" class="nav-group">
          <div class="nav-label">{{ group.label }}</div>
          <RouterLink
            v-for="item in group.items"
            :key="item.path"
            :to="item.path"
            active-class=""
            exact-active-class="active"
          >
            <AppIcon :name="item.icon" />
            <span>{{ item.label }}</span>
            <span class="nav-active-dot" aria-hidden="true"></span>
          </RouterLink>
        </div>
      </nav>
      <div class="sidebar-bottom">
        <span class="dot"></span>
        统一权限服务
        <small>按最新授权判定访问</small>
      </div>
    </aside>
    <div class="workspace">
      <header class="topbar">
        <span> {{ currentNavigation?.group }}<i>›</i>{{ currentNavigation?.label }} </span>
        <div class="profile">
          <span class="avatar">{{ session.me.user.name?.[0] }}</span>
          <div>
            {{ session.me.user.name }}
            <small>{{ session.me.user.username }}</small>
          </div>
          <button v-if="!workspaceSuspended" class="text-button" @click="showMyPermissions = true">我的权限</button>
          <button class="text-button" @click="logout">退出</button>
        </div>
      </header>
      <section class="content">
        <div class="page-heading">
          <div>
            <h1>{{ currentNavigation?.label || route.meta.title }}</h1>
            <p class="muted">{{ descriptions[route.path] }}</p>
          </div>
          <div v-show="workspaceVisible" id="page-actions" class="page-actions" :inert="!workspaceVisible"></div>
        </div>
        <div v-if="workspaceMounted" v-show="workspaceVisible" class="workspace-view" :inert="!workspaceVisible">
          <RouterView :key="route.path" />
        </div>
        <section v-if="!workspaceVisible" class="card panel">
          <h2 ref="unavailableHeading" tabindex="-1">
            {{ workspaceSuspended ? '暂时无法核验权限' : '当前页面不可用' }}
          </h2>
          <template v-if="workspaceSuspended">
            <p>编辑已暂停。重新核验权限后可继续。</p>
            <button class="secondary" :disabled="retryingAuthorization" @click="retryAuthorization">
              重新核验权限
            </button>
          </template>
          <template v-else>
            <p>当前账号没有该页面的访问权限。</p>
            <RouterLink to="/">返回工作台</RouterLink>
          </template>
        </section>
        <footer class="content-footer">
          市政公司统一权限管理系统
          <span>撤权即时生效 · 未授权访问默认拒绝</span>
        </footer>
      </section>
    </div>
  </div>
  <EffectivePermissions
    v-if="showMyPermissions && session.me && !workspaceSuspended && route.path !== '/login'"
    :key="session.token"
    title="我的有效权限"
    @close="showMyPermissions = false"
  />
  <div id="notice" :class="{ visible: session.notice }" role="status" aria-live="polite">
    {{ session.notice }}
  </div>
</template>
<style scoped>
.workspace-view {
  display: contents;
}
.page-heading h1 {
  font-size: 26px;
  letter-spacing: -0.5px;
  color: #182944;
}
.page-heading p {
  font-size: 12px;
  color: #8b9bb3;
  margin-bottom: 0;
}
.topbar {
  height: 70px;
}
.topbar > span {
  color: #8294af;
}
.content {
  padding-top: 32px;
}
.page-heading {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  flex-wrap: wrap;
  gap: 14px;
}
.page-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  margin-top: 4px;
}
.app-logo {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  grid-template-rows: repeat(2, 1fr);
  place-items: stretch;
  gap: 3px;
  width: 34px;
  height: 34px;
  padding: 8px;
  border-radius: 9px;
  box-shadow: 0 3px 10px #2563eb20;
}
.app-logo i {
  display: block;
  background: white;
  border-radius: 1px;
}
.app-logo i:last-child {
  opacity: 0.6;
}
.sidebar {
  padding: 24px 12px;
}
.sidebar .brand {
  gap: 11px;
  padding: 0 6px;
  color: #182944;
}
.sidebar .brand small {
  letter-spacing: 1.1px;
  font-size: 10px;
}
.sidebar-nav {
  margin-top: 32px;
  overflow-y: auto;
  padding-bottom: 22px;
}
.nav-group + .nav-group {
  margin-top: 25px;
}
.nav-label {
  margin: 0 14px 8px;
  color: #9ca9bc;
  font-size: 10px;
  letter-spacing: 0.5px;
}
.sidebar-nav a {
  display: flex;
  align-items: center;
  gap: 12px;
  min-height: 42px;
  margin: 3px 0;
  padding: 11px 14px;
  border-radius: 8px;
  color: #2e4261;
  font-size: 13px;
  font-weight: 550;
}
.sidebar-nav a:hover {
  background: #f5f8fd;
}
.sidebar-nav a.active {
  background: #edf3ff;
  color: #3865ec;
}
.sidebar-nav a .ui-icon {
  width: 18px;
  height: 18px;
  flex: 0 0 auto;
}
.nav-active-dot {
  display: none;
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: currentColor;
  margin-left: auto;
  flex: 0 0 auto;
}
.active .nav-active-dot {
  display: block;
}
@media (max-width: 720px) {
  .sidebar {
    padding: 14px 16px;
  }
  .sidebar-nav {
    display: flex;
    gap: 5px;
    overflow-x: auto;
    margin-top: 14px;
    padding: 0 0 3px;
  }
  .nav-group {
    display: contents;
  }
  .nav-label {
    display: none;
  }
  .sidebar-nav a {
    margin: 0;
    min-height: 38px;
    padding: 8px 11px;
    gap: 7px;
    font-size: 12px;
  }
  .sidebar-nav a .ui-icon {
    width: 16px;
    height: 16px;
  }
  .nav-active-dot,
  .active .nav-active-dot {
    display: none;
  }
}
</style>
