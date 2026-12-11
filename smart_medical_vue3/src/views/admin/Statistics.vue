<template>
<div>
    <h2>数据统计</h2>
    <el-card>
        <template #header>快速统计</template>
        <p>总预约数：{{stats.total||0}}</p>
        <p>已支付预约：{{stats.paid||0}}</p>
    </el-card>
</div>
</template>

<script setup lang="ts">
import {ref,onMounted} from "vue";
import {adminApi} from "@/api/admin";

const stats=ref({total:0,paid:0});

onMounted(async()=>{
    try{
        const r=await adminApi.getAppointmentStats();
        stats.value=r.data
    }catch(e){

    }
})
</script>

<style scoped>
h2 {
  margin-bottom: 16px;
}
</style>