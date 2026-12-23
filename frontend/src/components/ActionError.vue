<script setup lang="ts">
import { ref, watch } from 'vue'
import { errorField, errorMessage } from '../lib/http-error.ts'

const props = defineProps<{ error: unknown; title: string }>()
const alert = ref<HTMLElement | null>(null)

/** 失败后将原因滚入可见区域，保留原表单和焦点供继续修改。 */
watch(() => props.error, reason => {
  if (reason) alert.value?.scrollIntoView({ block: 'nearest' })
}, { flush: 'post' })
</script>

<template>
  <section v-if="error" ref="alert" class="error action-error" role="alert">
    <strong>{{ title }}</strong>
    <div>{{ typeof error === 'string' ? error : errorMessage(error) }}</div>
    <details v-if="errorField(error, 'code') || errorField(error, 'requestId')">
      <summary>技术详情</summary>
      <div v-if="errorField(error, 'code')">错误码 {{ errorField(error, 'code') }}</div>
      <div v-if="errorField(error, 'requestId')">请求号 {{ errorField(error, 'requestId') }}</div>
    </details>
  </section>
</template>

<style scoped>
.action-error {
  display: block;
  padding: 12px 16px;
  margin: 12px 0;
  background: #fff4f2;
  color: #95281f;
  border: 1px solid #f8c8c2;
  border-left: 4px solid #ce382f;
  border-radius: 8px;
  line-height: 1.65;
  white-space: pre-line;
  overflow-wrap: anywhere;
}
.action-error strong { display: block; font-size: 15px; }
.action-error details { margin-top: 6px; font-size: 12px; }
.action-error summary { width: fit-content; cursor: pointer; }
</style>
