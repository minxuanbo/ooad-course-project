<script setup lang="ts">
import { computed, ref } from 'vue'
import { api, notify } from '../api.ts'
import type { ApiData } from '../types/contracts'
import ActionError from './ActionError.vue'
import Modal from './Modal.vue'
import Pagination from './Pagination.vue'

const emit = defineEmits(['close', 'imported'])
const file = ref<File>()
const preview = ref<ApiData<'/users/import/preview', 'POST'>>()
const password = ref('')
const error = ref<unknown>()
const needsReview = ref(false)
const pending = ref<'' | 'template' | 'preview' | 'confirm'>('')
const page = ref(0)
const pageSize = 5
const visibleErrors = computed(() =>
  preview.value?.errors.slice(page.value * pageSize, (page.value + 1) * pageSize) ?? [],
)
const passed = computed(() => {
  const result = preview.value
  return result && result.total >= 1 && result.total <= 500 &&
    result.valid === result.total && result.errors.length === 0
})
const tooLong = computed(() => new TextEncoder().encode(password.value).length > 72)

/** 文件链接仅在当前页面临时存在，不携带登录凭据。 */
function download(blob: Blob, name: string) {
  const link = document.createElement('a')
  link.href = URL.createObjectURL(blob)
  link.download = name
  link.click()
  setTimeout(() => URL.revokeObjectURL(link.href), 1000)
}

/** 部门清单由服务端依照当前管理范围生成，不能复用其他人的模板。 */
async function template() {
  if (pending.value) return
  pending.value = 'template'
  error.value = null
  try {
    download(await api('/users/import/template'), '员工导入模板.xlsx')
  } catch (cause) {
    error.value = cause
  } finally {
    pending.value = ''
  }
}

/** 导出时转义双引号，避免工号或提示被表格软件作为公式运行。 */
function csvCell(text: string) {
  const plain = /^\s*[=+@\-＝＋＠－]/u.test(text) ? "'" + text : text
  return '"' + plain.replaceAll('"', '""') + '"'
}

function exportErrors() {
  if (!preview.value?.errors.length) return
  const rows = preview.value.errors.map(item =>
    [item.row, csvCell(item.username ?? ''), csvCell(item.message)].join(','),
  )
  const contents = '\uFEFF表格行号,工号,问题原因\r\n' + rows.join('\r\n')
  download(new Blob([contents], { type: 'text/csv;charset=utf-8' }), '员工导入错误明细.csv')
}

/** 换文件后必须重新预检。文件内容和每行数据均由服务端验证。 */
function choose(event: Event) {
  const selected = (event.target as HTMLInputElement).files?.[0]
  file.value = undefined
  preview.value = undefined
  password.value = ''
  needsReview.value = false
  error.value = null
  if (!selected) return
  if (!/\.xlsx$/i.test(selected.name)) error.value = '请选择 .xlsx 格式的工作簿。'
  else if (!selected.size) error.value = '不能上传空文件。'
  else if (selected.size > 2 * 1024 * 1024) error.value = '文件不能超过 2 MiB。'
  else file.value = selected
}

/** 预检不发送初始口令，也不创建员工。 */
async function inspect() {
  if (!file.value || pending.value) return
  const data = new FormData()
  data.set('file', file.value)
  pending.value = 'preview'
  preview.value = undefined
  page.value = 0
  needsReview.value = false
  error.value = null
  try {
    preview.value = await api('/users/import/preview', 'POST', data)
  } catch (cause) {
    error.value = cause
  } finally {
    pending.value = ''
  }
}

/** 确认提交原文件，服务端会重新检查。失败后必须再次预检才能提交。 */
async function confirm() {
  if (!file.value || pending.value || !passed.value || !password.value.trim() || tooLong.value) return
  const data = new FormData()
  data.set('file', file.value)
  data.set('initialPassword', password.value)
  pending.value = 'confirm'
  error.value = null
  try {
    const result = await api('/users/import/confirm', 'POST', data)
    notify('已导入 ' + result.created + ' 名员工。')
    emit('imported')
  } catch (cause) {
    error.value = cause
    needsReview.value = true
    preview.value = undefined
  } finally {
    password.value = ''
    pending.value = ''
  }
}
</script>

<template>
  <Modal title="批量导入员工" :busy="!!pending" @close="emit('close')">
    <section class="import-template">
      <div>
        <h3>1. 填写 Excel 模板</h3>
        <p>填写工号、姓名，从下拉列表选择所属部门。手机号码和岗位可留空。</p>
      </div>
      <button type="button" class="secondary" :disabled="!!pending" @click="template">下载模板</button>
    </section>
    <form id="employee-import" @submit.prevent="confirm">
      <h3>2. 上传并预检</h3>
      <p id="file-help">仅支持 .xlsx 文件，每次 1 至 500 人，最大 2 MiB。预检不会创建员工。</p>
      <input type="file" aria-label="员工导入文件" aria-describedby="file-help" accept=".xlsx"
        :disabled="!!pending" @change="choose" />
      <ActionError :error="error" title="导入未完成" />
      <p v-if="needsReview">核对人员列表和文件内容后，请重新预检。</p>
      <template v-if="preview">
        <div class="result" :class="{ invalid: !passed }" role="status">
          <strong v-if="passed">全部通过，共 {{ preview.total }} 名员工。</strong>
          <strong v-else>共 {{ preview.total }} 人，{{ preview.valid }} 人通过。请修正后重新上传。</strong>
          <button v-if="preview.errors.length" type="button" class="text-button" @click="exportErrors">
            下载错误明细
          </button>
        </div>
        <template v-if="preview.errors.length">
          <table aria-label="导入错误明细">
            <thead><tr><th>行号</th><th>工号</th><th>问题原因</th></tr></thead>
            <tbody>
              <tr v-for="(item, index) in visibleErrors" :key="index">
                <td>{{ item.row }}</td><td>{{ item.username || '—' }}</td><td>{{ item.message }}</td>
              </tr>
            </tbody>
          </table>
          <Pagination v-if="preview.errors.length > pageSize" :page="page" :size="pageSize"
            :total="preview.errors.length" :busy="!!pending" @change="page = $event" />
        </template>
      </template>
      <template v-if="passed">
        <h3>3. 设置初始口令</h3>
        <p>本批员工使用相同的初始口令。确认时将重新核对全部数据，有错误则整批不导入。</p>
        <label>统一初始口令
          <input v-model="password" type="password" autocomplete="new-password" :disabled="!!pending" required />
        </label>
        <p v-if="tooLong" class="error" role="alert">初始口令最多 72 个 UTF-8 字节。</p>
      </template>
    </form>
    <template #actions>
      <footer class="dialog-actions">
        <button type="button" class="secondary" :disabled="!!pending" @click="emit('close')">取消</button>
        <button v-if="passed" type="submit" form="employee-import" class="primary"
          :disabled="!!pending || !password.trim() || tooLong">
          {{ pending === 'confirm' ? '正在导入…' : '确认导入' }}
        </button>
        <button v-else type="button" class="primary" :disabled="!!pending || !file" @click="inspect">
          {{ pending === 'preview' ? '正在预检…' : '开始预检' }}
        </button>
      </footer>
    </template>
  </Modal>
</template>

<style scoped>
.import-template, .result {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  padding: 14px 16px;
  border-radius: 8px;
  background: #f1f5ff;
}
h3 { font-size: 15px; margin: 20px 0 8px; }
.import-template h3 { margin-top: 0; }
p { margin: 0; line-height: 1.65; font-size: 13px; color: #536885; }
input[type=file] { margin-top: 12px; width: 100%; }
input[type=file]::file-selector-button {
  margin-right: 12px;
  border: 0;
  border-radius: 4px;
  padding: 6px 12px;
  background: #edf3ff;
  color: #2655bf;
  cursor: pointer;
}
.result { margin: 16px 0 8px; background: #edfaf4; color: #126c45; font-size: 14px; }
.result.invalid { background: #fff4ed; color: #973b22; }
table { width: 100%; min-width: 0; table-layout: fixed; }
th:first-child { width: 65px; }
th:nth-child(2) { width: 30%; }
td, th { white-space: normal; overflow-wrap: anywhere; padding: 10px; }
</style>
