<template>
<div>
    <h2>我的排班</h2>
    <div style="margin-bottom:16px;display:flex;gap:8px">
        <el-button type="primary" @click="showAdd=true">添加排班</el-button>
        <el-button @click="showBatch=true">批量添加</el-button>
    </div>
    <el-table :data="schedules" border>
        <el-table-column prop="scheduleDate" label="日期"/>
        <el-table-column prop="period" label="时段">
            <template #default="{row}">
                <span>{{row.period}}</span>
            </template>
        </el-table-column>
        <el-table-column prop="maxPatients" label="号源数"/>
        <el-table-column prop="reservedCount" label="已预约"/>
    </el-table>
    <div class="pagination-bar">
        <el-pagination
            v-model:current-page="page"
            v-model:page-size="size"
            :page-sizes="[10, 20, 50]"
            :total="total"
            layout="total, sizes, prev, pager, next, jumper"
            background
            @size-change="load"
            @current-change="load"
        />
    </div>
    <el-dialog v-model="showAdd" title="添加排班" width="400px">
        <el-form :model="form">
            <el-form-item label="日期">
                <el-date-picker v-model="form.scheduleDate" type="date" value-format="YYYY-MM-DD"/>
            </el-form-item>
            <el-form-item label="时段">
                <el-select v-model="form.period">
                    <el-option label="上午" value="AM"/>
                    <el-option label="下午" value="PM"/>
                </el-select>
            </el-form-item>
            <el-form-item label="最大号源数">
                <el-input-number v-model="form.maxPatients" :min="1" :max="100"/>
            </el-form-item>
        </el-form>
        <template #footer>
            <el-button @click="showAdd=false">取消</el-button>
            <el-button type="primary" @click="addSchedule">保存</el-button>
        </template>
    </el-dialog>
    <el-dialog v-model="showBatch" title="批量添加排班" width="400px">
        <el-form :model="batch">
            <el-form-item label="开始日期">
                <el-date-picker v-model="batch.startDate" type="date" value-format="YYYY-MM-DD"/>
            </el-form-item>
            <el-form-item label="结束日期">
                <el-date-picker v-model="batch.endDate" type="date" value-format="YYYY-MM-DD"/>
            </el-form-item>
            <el-form-item label="每周重复">
                <el-checkbox-group v-model="batch.weekDays">
                    <el-checkbox :label="1">周一</el-checkbox>
                    <el-checkbox :label="2">周二</el-checkbox>
                    <el-checkbox :label="3">周三</el-checkbox>
                    <el-checkbox :label="4">周四</el-checkbox>
                    <el-checkbox :label="5">周五</el-checkbox>
                    <el-checkbox :label="6">周六</el-checkbox>
                    <el-checkbox :label="7">周日</el-checkbox>
                </el-checkbox-group>
            </el-form-item>
            <el-form-item label="时段">
                <el-select v-model="batch.period">
                    <el-option label="上午" value="AM"/>
                    <el-option label="下午" value="PM"/>
                </el-select>
            </el-form-item>
            <el-form-item label="最大号源数">
                <el-input-number v-model="batch.maxPatients" :min="1" :max="100"/>
            </el-form-item>
        </el-form>
        <template #footer>
            <el-button @click="showBatch=false">取消</el-button>
            <el-button type="primary" @click="doBatch">保存</el-button>
        </template>
    </el-dialog>
</div>
</template>

<script setup lang="ts">
import {ref,onMounted} from "vue";
import {doctorApi} from "@/api/doctor";
import {ElMessage} from "element-plus";

const schedules=ref([]),
    showAdd=ref(false),
    showBatch=ref(false),
    form=ref({scheduleDate:"",period:"AM",maxPatients:20}),
    batch=ref({startDate:"",endDate:"",weekDays:[1,2,3,4,5],period:"AM",maxPatients:20}),
    page=ref(1),
    size=ref(10),
    total=ref(0);

async function load(){
    const r=await doctorApi.getSchedules({page:page.value,size:size.value});
    schedules.value=r.data.records || [];
    total.value=r.data.total || 0;
}

async function addSchedule(){
    await doctorApi.addSchedule(form.value);
    ElMessage.success("添加成功");
    showAdd.value=false;
    page.value=1;
    load()
}

async function doBatch(){
    await doctorApi.batchSchedule(batch.value);
    ElMessage.success("批量添加成功");
    showBatch.value=false;
    page.value=1;
    load()
}

onMounted(load)

</script>

<style scoped>
.pagination-bar {
    margin-top: 16px;
    display: flex;
    justify-content: flex-end;
}
</style>
