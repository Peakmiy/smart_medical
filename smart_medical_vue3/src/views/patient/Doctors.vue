<template>
<div>
    <van-cell-group inset>
        <van-cell v-for="d in doctors" :key="d.id" :title="d.name" :label="d.title+' | '+d.specialty"
            is-link @click="$router.push('/patient/doctor/'+d.id)"/>
        </van-cell-group><van-empty v-if="!loading&&!doctors.length" description="暂无医生"/>
</div>
</template>

<script setup lang="ts">
import {ref,onMounted} from "vue";
import {useRoute} from "vue-router";
import {patientApi} from "@/api/patient";

const route=useRoute(),
    doctors=ref([]),
    loading=ref(true);
    onMounted(async()=>{
        try{
            const r=await patientApi.getDoctorsByDept(Number(route.params.deptId));
            doctors.value=r.data
        }finally{
            loading.value=false
        }
    })
</script>