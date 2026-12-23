import { errorMessage } from './lib/http-error.ts'
import { createApp } from 'vue'
import { createRouter, createWebHistory } from 'vue-router'
import App from './App.vue'
import Login from './pages/Login.vue'
import Home from './pages/Home.vue'
import Users from './pages/Users.vue'
import EffectivePermissions from './components/EffectivePermissions.vue'
import Departments from './pages/Departments.vue'
import RoleConstraints from './pages/RoleConstraints.vue'
import Roles from './pages/Roles.vue'
import Resources from './pages/Resources.vue'
import AuditLogs from './pages/AuditLogs.vue'
import Applications from './pages/Applications.vue'
import ApplicationConfiguration from './pages/ApplicationConfiguration.vue'
import { session, refreshSession, notify, canRoute } from './api.ts'
import { applicationConfigurationWorkspace, canOpenWorkspace, workbenchWorkspace, workspaceNavigation } from './lib/workspaces.ts'
import './style.css'
const workspacePages = {
  '/applications': Applications,
  '/departments': Departments,
  '/users': Users,
  '/my-permissions': EffectivePermissions,
  '/roles': Roles,
  '/role-constraints': RoleConstraints,
  '/resources': Resources,
  '/logs': AuditLogs,
}
const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', component: Home, meta: { title: '工作台' } },
    { path: '/login', component: Login },
    ...workspaceNavigation
      .filter((workspace): workspace is Exclude<typeof workspace, typeof workbenchWorkspace> => workspace.path !== '/')
      .map((workspace) => ({
        path: workspace.path,
        component: workspacePages[workspace.path],
        meta: { title: workspace.label, workspace },
      })),
    {
      path: applicationConfigurationWorkspace.path,
      component: ApplicationConfiguration,
      meta: {
        title: applicationConfigurationWorkspace.label,
        workspace: applicationConfigurationWorkspace,
      },
    },
    { path: '/:pathMatch(.*)*', redirect: '/' },
  ],
})
/** 每次工作区导航读取最新能力，直达URL仍须通过服务端能力及范围。 */
router.beforeEach(async function (to) {
  if (to.path === '/login') return true
  if (!session.token) return '/login'
  try {
    await refreshSession()
    if (to.meta.workspace && !canOpenWorkspace(to.meta.workspace, canRoute, session.me?.user)) {
      notify('当前账号没有该页面的访问权限。')
      return '/'
    }
  } catch (error) {
    notify(errorMessage(error))
    return session.me ? false : '/login'
  }
  return true
})
createApp(App).use(router).mount('#app')
