<template>
<div>
    <h2>排班管理</h2>
    <el-select v-model="selectedDoctor" placeholder="按医生筛选" clearable 
            style="width:300px;
            margin-bottom:16px" @change="onDoctorChange">
        <el-option v-for="d in doctors" :key="d.id" :label="d.name" :value="d.id"/>
    </el-select>
    <el-table :data="tableData" border>
        <el-table-column prop="id" label="编号" width="80"/>
        <el-table-column prop="doctorId" label="医生ID" width="80"/>
        <el-table-column prop="scheduleDate" label="日期"/>
        <el-table-column prop="period" label="时段" width="80">
            <template #default="{row}">
                <span>{{row.period}}</span>
            </template>
        </el-table-column>
        <el-table-column prop="maxPatients" label="号源数" width="80"/>
        <el-table-column prop="reservedCount" label="已预约" width="80"/>
    </el-table>
    <div class="pagination-wrap">
        <el-pagination
            v-model:current-page="currentPage"
            v-model:page-size="pageSize"
            :page-sizes="[10, 20, 50]"
            :total="total"
            layout="total, sizes, prev, pager, next, jumper"
            @size-change="load"
            @current-change="load"
        />
    </div>
</div>
</template>

<script setup lang="ts">
import {ref,onMounted} from "vue";
import {adminApi} from "@/api/admin";

const tableData=ref([]),
    doctors=ref([]),
    selectedDoctor=ref<number|null>(null),
    currentPage=ref(1),
    pageSize=ref(10),
    total=ref(0);
    
async function load(){
    const p:any={
        page: currentPage.value,
        size: pageSize.value
    };
    if(selectedDoctor.value){
        p.doctorId=selectedDoctor.value;
    }
    const r=await adminApi.getSchedules(p);
    tableData.value=r.data.records || [];
    total.value=r.data.total || 0;
}

function onDoctorChange(){
    currentPage.value=1;
    load();
}

onMounted(async()=>{
    const r=await adminApi.getDoctors({page:1,size:100});
    doctors.value=r.data.records;
    load()
})

</script>

<style scoped>
.pagination-wrap {
  margin-top: 16px;
  display: flex;
  justify-content: flex-end;
}
</style>
