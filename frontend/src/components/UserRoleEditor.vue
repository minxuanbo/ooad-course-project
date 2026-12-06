<script setup lang="ts">
import type { User } from '../types/contracts'
import { canRoute } from '../api.ts'
import { canEditUserRoles, canReadUserRoleCandidates } from '../lib/presentation.ts'
import CollectionEditor from './CollectionEditor.vue'

defineProps<{ user: User }>()
defineEmits(['close', 'saved', 'invalidated'])
</script>

<template>
  <CollectionEditor
    :title="user.name + ' · 当前角色'"
    kind="roles"
    :target-id="user.id"
    :readonly="!canEditUserRoles(user, canRoute)"
    :browse-readonly="canReadUserRoleCandidates(user, canRoute)"
    @close="$emit('close')"
    @saved="$emit('saved')"
    @invalidated="$emit('invalidated')"
  />
</template>
