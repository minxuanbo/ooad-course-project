<script setup lang="ts">
import { ref } from 'vue'
import { api, notify, session, setToken } from '../api.ts'
import { errorMessage } from '../lib/http-error.ts'
import Modal from './Modal.vue'

defineEmits(['close'])
const oldPassword = ref('')
const newPassword = ref('')
const confirmPassword = ref('')
const error = ref('')
const busy = ref(false)

/** 与服务端一致，比较原始输入，保留首尾空白。 */
function validate() {
  if (!oldPassword.value) return '请输入旧密码'
  if (!newPassword.value.trim()) return '新密码不能为空或全为空格'
  if (new TextEncoder().encode(newPassword.value).length > 72) return '新密码不能超过 72 个 UTF-8 字节'
  if (newPassword.value === oldPassword.value) return '新密码不能与旧密码相同'
  if (newPassword.value !== confirmPassword.value) return '两次输入的新密码不一致'
  return ''
}

/** 服务端提交后会撤销本人的会话，响应不能清除之后登录的其他账号。 */
async function submit() {
  if (busy.value) return
  error.value = validate()
  if (error.value) return
  const token = session.token
  busy.value = true
  try {
    await api('/me/password', 'PUT', {
      oldPassword: oldPassword.value,
      newPassword: newPassword.value,
      confirmPassword: confirmPassword.value,
    })
    if (session.token === token) {
      setToken('')
      notify('密码已修改，请使用新密码重新登录。')
    }
  } catch (cause) {
    error.value = errorMessage(cause)
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <Modal title="修改密码" class="password-dialog" :busy="busy" @close="$emit('close')">
    <form id="change-password" class="password-form" @input="error = ''" @submit.prevent="submit">
      <input type="hidden" autocomplete="username" :value="session.me?.user.username" />
      <label>旧密码
        <input v-model="oldPassword" autofocus type="password" autocomplete="current-password"
          placeholder="请输入当前密码" required maxlength="200" :disabled="busy" />
      </label>
      <label>新密码
        <input v-model="newPassword" type="password" autocomplete="new-password"
          placeholder="请输入与旧密码不同的新密码" required :disabled="busy" />
      </label>
      <label>确认新密码
        <input v-model="confirmPassword" type="password" autocomplete="new-password"
          placeholder="请再次输入新密码" required :disabled="busy" />
      </label>
      <p class="password-hint">修改后，权限系统签发的现有登录令牌将失效，请用新密码重新登录。</p>
      <p v-if="error" class="error" role="alert">{{ error }}</p>
    </form>
    <template #actions>
      <div class="dialog-actions">
        <button class="secondary" type="button" :disabled="busy" @click="$emit('close')">取消</button>
        <button class="primary" form="change-password" type="submit"
          :disabled="busy || !oldPassword || !newPassword || !confirmPassword">
          {{ busy ? '正在修改…' : '确认修改' }}
        </button>
      </div>
    </template>
  </Modal>
</template>

<style scoped>
.management-dialog.password-dialog { width: min(460px, calc(100vw - 32px)); }
.password-form { display: grid; gap: 16px; }
.management-dialog .password-form > label { display: grid; gap: 6px; margin: 0; font-weight: 600; }
.password-form input { width: 100%; font-weight: 400; }
.password-form p { margin: 0; font-size: 13px; }
.password-hint { color: #63728d; }
</style>
