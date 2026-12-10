<template>
<div>
    <h2>问诊管理</h2>
    <el-table :data="list" border>
        <el-table-column prop="id" label="编号" width="80"/>
        <el-table-column label="状态">
            <template #default="{row}">
                <el-tag :type="row.status==='COMPLETED'?'success':'warning'">{{row.status==='COMPLETED'?'已完成':'进行中'}}</el-tag>
            </template>
        </el-table-column>
        <el-table-column prop="createTime" label="创建时间"/>
        <el-table-column label="操作" width="200">
            <template #default="{row}">
                <el-button v-if="row.status==='IN_PROGRESS'" type="primary" size="small" 
                    @click="$router.push('/doctor/consultation/'+row.appointmentId)">进入问诊
                </el-button>
                <el-button v-if="row.status==='IN_PROGRESS'" type="success" size="small" 
                    @click="finish(row.id)">完成问诊
                </el-button>
            </template>
        </el-table-column>
    </el-table>
</div>
</template>

<script setup lang="ts">
import {ref,onMounted} from "vue";
import {doctorApi} from "@/api/doctor";
import {ElMessage} from "element-plus";

const list=ref([]);

async function load(){
    const r=await doctorApi.getConsultations({page:1,size:100});
    list.value=r.data.records
}
async function finish(id:number){
    await doctorApi.finishConsultation(id);
    ElMessage.success("问诊已完成");
    load()
}

onMounted(load)

</script>