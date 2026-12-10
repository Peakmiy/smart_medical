<template>
<div>
    <van-nav-bar title="确认预约" left-arrow @click-left="$router.back()"/>
    <van-cell-group inset>
        <van-cell title="医生" :value="query.doctorId"/>
        <van-cell title="就诊日期" :value="query.date"/>
        <van-cell title="时段" :value="query.period"/>
    </van-cell-group>
    <div style="margin:16px">
        <van-button round block type="primary" @click="submit" :loading="loading">确认预约</van-button>
    </div>
</div>
</template>

<script setup lang="ts">
import {ref} from "vue";
import {useRoute,useRouter} from "vue-router";
import {patientApi} from "@/api/patient";
import {showToast} from "vant";

const route=useRoute(),router=useRouter(),query=route.query as any,loading=ref(false);

async function submit(){
    loading.value=true;
    try{
        await patientApi.createAppointment({
            doctorId:Number(query.doctorId),
            scheduleId:Number(query.scheduleId),
            appointmentDate:query.date,
            period:query.period});
        showToast("预约成功，请及时支付");
        router.push("/patient/appointments")
    }catch(e:any){
        showToast(e.response?.data?.message||"预约失败")
    }finally{
        loading.value=false}
    }
</script>