<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { api, session } from '../api.ts'
import AppIcon from '../components/AppIcon.vue'
import PageActions from '../components/PageActions.vue'
import Pagination from '../components/Pagination.vue'
import { queryPath } from '../lib/http-query.ts'
import { errorText, formatBeijingTime, RequestGeneration } from '../lib/presentation.ts'
import type { Schema } from '../types/contracts'

const result = ref<Schema<'WorkbenchVO'> | null>(null)
const busy = ref(false), error = ref(''), search = ref(''), applied = ref('')
const generation = new RequestGeneration()
const requestedPage = ref(0)
const applications = computed(() => result.value?.applications.map(withLink) ?? [])
const recent = computed(() => result.value?.recent.map(withLink) ?? [])

function withLink<T extends Schema<'WorkbenchEntryVO'>>(entry: T) {
  return { ...entry, link: entryLink(entry) }
}
const user = computed(() => session.me?.user)

/** 只打开登记的 HTTP(S) 地址，不向新窗口发送当前会话或来源地址。 */
function entryLink(entry: Schema<'WorkbenchEntryVO'>) {
  if (entry.code === 'rbac' || !entry.entryUrl) return undefined
  try {
    const url = new URL(entry.entryUrl)
    if (!['http:', 'https:'].includes(url.protocol) || url.username || url.password || url.hash) return undefined
    return url.href
  } catch {
    return undefined
  }
}

/** 搜索只在提交时生效，翻页和刷新沿用已提交的条件。 */
async function load(page = 0, keyword = applied.value) {
  const version = generation.next()
  requestedPage.value = page
  applied.value = keyword.trim()
  busy.value = true
  error.value = ''
  try {
    const data = await api(queryPath('/me/workbench', { page, size: 6, q: applied.value || undefined }))
    if (!generation.current(version)) return
    if (page > 0 && page * data.size >= data.total) {
      await load(Math.max(0, Math.ceil(data.total / data.size) - 1))
      return
    }
    result.value = data
  } catch (reason) {
    if (!generation.current(version)) return
    result.value = null
    error.value = errorText(reason)
  } finally {
    if (generation.current(version)) busy.value = false
  }
}

function reset() {
  search.value = ''
  return load(0, '')
}

onMounted(() => load())
onUnmounted(() => generation.cancel())
</script>

<template>
  <PageActions :busy="busy" @refresh="load(requestedPage)" />
  <div class="portal">
    <section class="welcome">
      <div>
        <h2>你好，{{ user?.name }}</h2>
        <div class="identity">
          <span>工号 {{ user?.username }}</span>
          <span v-if="user?.departmentName">{{ user.departmentName }}</span>
          <span v-if="result?.position">{{ result.position }}</span>
        </div>
      </div>
      <svg viewBox="0 0 380 132" aria-hidden="true">
        <circle cx="237" cy="91" r="80" fill="#dbeafe" />
        <path fill="#cbdefc" d="M20 132v-30h38V78h32v-9h30v63h142V52h35v31h42v49Z" />
        <g fill="#eef6ff" stroke="#9cbef6" stroke-width="1.6" stroke-linejoin="round">
          <path d="M75 132V85l53-18v65m-8 0V50l35-20 34 20v82m-34-102v102m35 0V82l45-19v69m0-59 26 11v48m6 0V91h44v41"/>
          <path d="M66 132h271M130 59l16-9m-16 23 16-9m-16 24 16-9m-16 24 16-9m-16 24 16-9m20-59 14 9m-14 5 14 9m-14 6 14 9m-14 6 14 9m-14 6 14 9m28-27v34m13-40v40m60-22h15m-15 12h15"/>
        </g>
        <path fill="#4278e8" d="M246 20l33 12v23c0 23-14 37-33 45-19-8-33-22-33-45V32Z" />
        <path d="m232 58 10 10 20-23" fill="none" stroke="#fff" stroke-linecap="round" stroke-linejoin="round" stroke-width="5"/>
      </svg>
    </section>
    <section class="card apps" :aria-busy="busy">
      <div class="section-head">
        <h2>我的应用 <small v-if="result">{{ result.total }}</small></h2>
        <form role="search" @submit.prevent="load(0, search)">
          <input v-model="search" aria-label="搜索我的应用" type="search" maxlength="100" placeholder="应用名称或编码" />
          <button class="primary" :disabled="busy">搜索</button>
          <button v-if="applied" class="secondary" type="button" @click="reset">清空</button>
        </form>
      </div>
      <p v-if="error" role="alert">{{ error }} <button class="secondary" @click="load(requestedPage)">重试</button></p>
      <p v-else-if="!result" class="muted" role="status">正在读取应用…</p>
      <template v-else>
        <p v-if="!result.applications.length" class="muted" role="status">未找到匹配的应用</p>
        <div class="entries" :inert="busy">
          <article v-for="entry in applications" :key="entry.code" class="app-entry">
            <span class="tile" :class="{ current: entry.code === 'rbac' }">
              <AppIcon v-if="entry.code === 'rbac'" name="shield" />
              <template v-else>{{ Array.from(entry.name)[0] }}</template>
            </span>
            <div class="entry-text"><strong>{{ entry.name }}</strong><small>{{ entry.code }}</small></div>
            <a v-if="entry.link" :href="entry.link" target="_blank" rel="noopener noreferrer"
              :aria-label="'进入应用 ' + entry.name + '（新窗口）'">进入应用 ↗</a>
            <span v-else class="muted">{{ entry.code === 'rbac' ? '当前系统' : '暂未配置入口' }}</span>
          </article>
        </div>
        <Pagination v-if="result.total > result.size" :page="result.page" :size="result.size"
          :total="result.total" :busy="busy" @change="load" />
      </template>
    </section>
    <div v-if="result" class="personal" :inert="busy">
      <section class="card">
        <h2><AppIcon name="history" />最近使用</h2>
        <p v-if="!result.historyAvailable" class="muted">登录记录暂时不可用</p>
        <p v-else-if="!result.recent.length" class="muted">暂无使用记录</p>
        <div v-for="entry in recent" :key="entry.code" class="recent">
          <a v-if="entry.link" :href="entry.link" target="_blank" rel="noopener noreferrer">{{ entry.name }} ↗</a>
          <span v-else>{{ entry.name }}</span>
          <time :datetime="entry.occurredAt">{{ formatBeijingTime(entry.occurredAt).slice(0, 16) }}</time>
        </div>
      </section>
      <section class="card">
        <h2><AppIcon name="shield" />账号安全</h2>
        <p v-if="!result.historyAvailable" class="muted">登录记录暂时不可用</p>
        <p v-else-if="!result.previousLogin" class="muted">暂无上次登录记录</p>
        <dl v-else>
          <dt>上次登录时间</dt><dd>{{ formatBeijingTime(result.previousLogin.occurredAt).slice(0, 19) }}</dd>
          <dt>上次登录 IP</dt><dd>{{ result.previousLogin.maskedIp || '未记录' }}</dd>
        </dl>
      </section>
    </div>
  </div>
</template>

<style scoped>
.portal { display: grid; gap: 18px; min-width: 0; }
.welcome { position: relative; display: flex; align-items: center; min-height: 132px; padding: 26px 30px; background: linear-gradient(105deg,#e8f1ff,#f1f7ff); border: 1px solid #dae8fb; border-radius: 12px; overflow: hidden; }
.welcome > div { z-index: 1; max-width: 68%; overflow-wrap: anywhere; }
.welcome svg { position: absolute; right: 0; bottom: 0; width: min(36%,380px); }
.portal h2 { display: flex; align-items: center; gap: 9px; margin: 0; color: #19345e; font-size: 16px; }
.welcome h2 { font-size: 24px; margin-bottom: 9px; }
.identity { display: flex; flex-wrap: wrap; gap: 6px 14px; color: #536a8c; font-size: 13px; }
.identity span + span { border-left: 1px solid #c9d8ee; padding-left: 14px; }
.portal .card { min-width: 0; padding: 22px 24px; }
.section-head, .recent, form { display: flex; flex-wrap: wrap; align-items: center; gap: 10px; justify-content: space-between; }
.section-head { margin-bottom: 18px; }
h2 small { font-size: 12px; background: #edf3ff; padding: 1px 8px; color: #3267cb; border-radius: 12px; }
form input { width: 210px; max-width: 100%; }
form button { font-size: 13px; padding: 8px 14px; }
.entries { display: grid; grid-template-columns: repeat(auto-fit,minmax(min(100%,260px),1fr)); gap: 14px; }
.app-entry { min-width: 0; display: grid; grid-template-columns: 44px 1fr; align-items: center; gap: 12px; padding: 18px; border: 1px solid #dfe6f1; border-radius: 10px; }
.app-entry:has(a):hover { border-color: #87b2fa; background: #f9fbff; }
.tile { display: grid; place-items: center; width: 44px; height: 44px; background: #e3f6f2; color: #128572; font-size: 19px; font-weight: 600; border-radius: 12px; }
.tile.current { background: #e6efff; color: #3267d4; }
.tile .ui-icon { width: 24px; height: 24px; }
.entry-text, .recent { overflow-wrap: anywhere; }
.entry-text small { display: block; color: #687a97; font-size: 12px; }
.app-entry > :last-child { grid-column: 2; font-size: 13px; justify-self: start; }
.portal a { text-decoration: none; color: #245fcd; font-weight: 500; }
.portal a:hover { text-decoration: underline; }
.personal { display: grid; grid-template-columns: 1.35fr 1fr; gap: 18px; }
.personal h2 { margin-bottom: 12px; }
.personal .ui-icon { color: #4779ca; }
.recent { padding: 10px 0; font-size: 13px; }
.recent + .recent { border-top: 1px solid #edf1f7; }
time,dt { color: #657694; font-size: 13px; }
dl { display: grid; grid-template-columns: auto 1fr; gap: 14px; margin: 20px 0 0; }
dd { text-align: right; margin: 0; font-size: 13px; }
@media(max-width: 940px) {
  .personal { grid-template-columns: 1fr; }
  .welcome { padding: 20px; }
  .portal .card { padding: 16px; }
  form { width: 100%; gap: 6px; }
  form input { width: 0; flex: 1; min-width: 86px; }
  .identity span + span { border: 0; padding: 0; }
}
</style>
