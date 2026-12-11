<template>
  <el-config-provider :message="messageConfig">
    <router-view />
  </el-config-provider>
</template>

<script setup lang="ts">
const messageConfig = {
  offset: 80
}
</script>
