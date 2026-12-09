<script setup lang="ts">
import type { User } from '../types/contracts'
import { canRoute } from '../api.ts'
import { canEditUserRoles, canReadUserRoleCandidates } from '../lib/presentation.ts'
import CollectionEditor from './CollectionEditor.vue'

defineProps<{ user: Pick<User, 'id' | 'name' | 'writable'>; initialAssignment?: boolean }>()
defineEmits(['close', 'saved', 'invalidated'])
</script>

<template>
  <CollectionEditor
    :title="user.name + (initialAssignment ? ' · 分配初始角色' : ' · 当前角色')"
    :cancel-label="initialAssignment ? '跳过分配' : undefined"
    :check-role-snapshot="initialAssignment"
    kind="roles"
    :target-id="user.id"
    :readonly="!canEditUserRoles(user, canRoute)"
    :browse-readonly="canReadUserRoleCandidates(user, canRoute)"
    @close="$emit('close')"
    @saved="$emit('saved')"
    @invalidated="$emit('invalidated')"
  />
</template>
