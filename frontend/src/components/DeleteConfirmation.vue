<script setup lang="ts">
import { ref } from 'vue'
import { notify } from '../api.ts'
import { errorStatus } from '../lib/http-error.ts'
import Modal from './Modal.vue'
import ActionError from './ActionError.vue'

const props = defineProps<{
  kind: '应用' | '角色'
  target: { name: string; code: string }
  allowed: boolean
  remove: () => Promise<unknown>
}>()
const emit = defineEmits(['close', 'removed'])
const busy = ref(false)
const denied = ref(false)
const error = ref<unknown>()

/** 删除不可撤销。确认时再次核对操作资格，引用冲突由服务端给出具体原因。 */
async function confirmRemoval() {
  if (busy.value || denied.value || !props.allowed) return
  busy.value = true
  error.value = null
  try {
    await props.remove()
    notify(props.kind + '已删除。')
    emit('removed')
  } catch (cause) {
    error.value = cause
    denied.value = errorStatus(cause) === 403 || errorStatus(cause) === 404
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <Modal :title="'删除' + kind" :busy="busy" @close="emit('close')">
    <p>确认永久删除{{ kind }}「<strong>{{ target.name }}</strong>」（{{ target.code }}）？</p>
    <p>删除后无法恢复。如需暂时停止使用，请取消并选择「停用」。</p>
    <ActionError :error="error" :title="kind + '未删除'" />
    <footer class="dialog-actions">
      <button type="button" class="secondary" :disabled="busy" @click="emit('close')">取消</button>
      <button v-if="allowed && !denied" type="button" class="danger" :disabled="busy" @click="confirmRemoval">
        确认删除
      </button>
    </footer>
  </Modal>
</template>
