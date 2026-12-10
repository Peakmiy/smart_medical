<template>
<div>
    <van-cell-group inset>
        <van-cell v-for="d in depts" :key="d.id" :title="d.name" :label="d.description"
        is-link @click="$router.push('/patient/doctors/'+d.id)"/>
    </van-cell-group>
</div>
</template>

<script setup lang="ts">
import {ref,onMounted} from "vue";
import {patientApi} from "@/api/patient";

const depts=ref([]);
onMounted(async()=>{
    const r=await patientApi.getDepartments();
    depts.value=r.data
})
</script>