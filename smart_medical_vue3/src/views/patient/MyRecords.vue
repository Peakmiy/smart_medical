<template>
    <div>
        <van-cell-group inset v-if="records.length">
            <van-cell v-for="r in records" :key="r.id" :title="'在线问诊 #'+r.id" :label="r.createTime+' '+r.status" is-link @click="$router.push('/patient/record/'+r.appointmentId)"/>
        </van-cell-group>
        <van-empty v-else description="暂无就诊记录"/>
    </div>
</template>
<script setup>
import {ref,onMounted} from "vue";
import {patientApi} from "@/api/patient";
const records=ref([]);
onMounted(async()=>{
    try{
        const r=await patientApi.getConsultations({page:1,size:50});
        records.value=r.data.records
    }catch(e){

    }
})</script>