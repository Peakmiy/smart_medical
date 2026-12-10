<template>
<div>
    <h2>预约管理</h2>
    <el-tabs v-model="tab">
        <el-tab-pane label="全部" name=""/>
        <el-tab-pane label="已支付" name="PAID"/>
        <el-tab-pane label="就诊中" name="IN_PROGRESS"/>
        <el-tab-pane label="已完成" name="COMPLETED"/>
    </el-tabs>
    <el-table :data="list" border>
    <el-table-column prop="id" label="编号" width="80"/>
    <el-table-column prop="appointmentDate" label="就诊日期"/>
    <el-table-column prop="period" label="时段">
        <template #default="{row}">
            <span>{{row.period}}</span>
        </template>
    </el-table-column>
    <el-table-column prop="status" label="状态">
        <template #default="{row}">
            <el-tag :type="row.status==='PAID'?'':row.status==='COMPLETED'?'success':'info'">
                {{row.status==='UNPAID'?'待支付':row.status==='PAID'?'已支付':row.status==='IN_PROGRESS'?'就诊中':row.status==='COMPLETED'?'已完成':'已取消'}}
            </el-tag>
        </template>
    </el-table-column>
        <el-table-column label="操作" width="200">
            <template #default="{row}">
                <el-button v-if="row.status==='PAID'" type="primary" size="small" @click="confirm(row.id)">确认接诊</el-button>
                <el-button v-if="row.status==='IN_PROGRESS'" size="small" @click="$router.push('/doctor/consultation/'+row.id)">进入问诊</el-button>
            </template>
        </el-table-column>
    </el-table>
</div>
</template>

<script setup lang="ts">
import {ref,watch,onMounted} from "vue";
import {doctorApi} from "@/api/doctor";
import {ElMessage} from "element-plus";

const tab=ref(""),list=ref([]);
async function load(){
    try {
        // 医生"已支付"tab 需包含 PAID + IN_PROGRESS（已确认接诊的也属于已支付范畴）
        let status = tab.value || undefined;
        const r=await doctorApi.getAppointments({
            status: status,page:1,size:100
        });
        console.log('[DoctorAppointments] res:', r)
        console.log('[DoctorAppointments] records:', r.data?.records)
        // 如果选的是"已支付"（PAID），前端额外包含 IN_PROGRESS 状态
        if(tab.value === 'PAID') {
            list.value = r.data.records.filter((a: any) =>
                a.status === 'PAID' || a.status === 'IN_PROGRESS'
            );
        } else {
            list.value = r.data.records
        }
    } catch (e) {
        console.error('[DoctorAppointments] load failed:', e)
    }
}
async function confirm(id:number){
    await doctorApi.confirmAppointment(id);
    ElMessage.success("已确认接诊");
    load()
}
onMounted(load);
watch(tab,load)
</script>