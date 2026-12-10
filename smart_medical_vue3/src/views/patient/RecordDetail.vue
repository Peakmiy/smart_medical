<template>
<div>
    <div v-if="loading" style="padding:40px;text-align:center">
        <van-loading type="spinner">加载中...</van-loading>
    </div>

    <template v-else>
        <van-cell-group inset v-if="record">
            <van-cell title="主诉" :label="record.chiefComplaint||'-'"/>
            <van-cell title="现病史" :label="record.presentIllness||'-'"/>
            <van-cell title="既往史" :label="record.pastHistory||'-'"/>
            <van-cell title="诊断" :label="record.diagnosis||'-'"/>
            <van-cell title="医嘱" :label="record.advice||'-'"/>
            <van-cell title="创建时间" :label="formatTime(record.createTime)"/>
        </van-cell-group>

        <van-empty v-else description="该预约暂无病历记录" />

        <template v-if="record">
            <van-divider>处方列表</van-divider>
            <van-cell-group inset v-if="prescriptions.length">
                <van-cell v-for="p in prescriptions" :key="p.id"
                    :title="p.medicineName || '药品 #'+p.medicineId"
                    :label="formatPrescription(p)"/>
            </van-cell-group>
            <van-empty v-else description="暂无处方" />
        </template>
    </template>
</div>
</template>

<script setup lang="ts">
import {ref,onMounted} from 'vue'
import {useRoute} from 'vue-router'
import {patientApi} from '@/api/patient'

const route=useRoute()
const record=ref<any>(null)
const prescriptions=ref<any[]>([])
const loading=ref(true)

function formatTime(t:any){
    if(!t) return '-'
    if(typeof t === 'string') return t.replace('T',' ').substring(0,19)
    return new Date(t).toLocaleString('zh-CN')
}

function formatPrescription(p:any){
    const parts: string[] = []
    if(p.dosage) parts.push('用量: '+p.dosage)
    if(p.usageMethod) parts.push(p.usageMethod)
    if(p.days) parts.push(p.days+' 天')
    if(p.specification) parts.push('规格: '+p.specification)
    if(p.notes) parts.push('备注: '+p.notes)
    return parts.join(' | ') || '-'
}

onMounted(async()=>{
    const appointmentId = Number(route.params.appointmentId)
    try{
        const r = await patientApi.getMedicalRecord(appointmentId)
        record.value = r.data
        if(r.data && r.data.id){
            const r2 = await patientApi.getPrescriptions(r.data.id)
            prescriptions.value = Array.isArray(r2.data) ? r2.data : (r2.data?.records || [])
        }
    }catch(e:any){
        console.error('加载病历失败', e)
        // 404 之类的视为没有病历
        record.value = null
    }finally{
        loading.value = false
    }
})
</script>
