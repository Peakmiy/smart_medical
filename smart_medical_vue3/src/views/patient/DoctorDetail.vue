<template>
<div>
    <van-cell-group v-if="doctor">
        <van-cell :title="doctor.name" :label="doctor.title+' '+doctor.specialty"/>
        <van-cell title="所属科室" :value="doctor.deptId"/>
        <van-cell title="个人简介" :label="doctor.intro||'暂无简介'"/>
    </van-cell-group>
    <van-divider>本月排班</van-divider>
    <van-cell-group inset v-if="schedules.length">
        <van-cell v-for="s in schedules" :key="s.id" :title="s.scheduleDate" :value="s.period+' '+s.reservedCount+'/'+s.maxPatients" 
            is-link @click="$router.push({path:'/patient/appointment',
            query:{doctorId:doctor.id,scheduleId:s.id,date:s.scheduleDate,period:s.period}})"/>
    </van-cell-group>
    <van-empty v-else-if="!schedulesLoading" description="暂无排班"/>
</div>
</template>

<script setup lang="ts">
import {ref,onMounted} from "vue";
import {useRoute} from "vue-router";
import {patientApi} from "@/api/patient";

const route=useRoute(),
    doctor=ref<any>(null),
    schedules=ref([]),
    schedulesLoading=ref(true);
    onMounted(async()=>{
        try{
            const r1=await patientApi.getDoctorDetail(Number(route.params.id));
            doctor.value=r1.data;
            const r2=await patientApi.getDoctorSchedules(Number(route.params.id));
            schedules.value=r2.data
        }finally{
            schedulesLoading.value=false
        }
    })
</script>