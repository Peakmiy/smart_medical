<template>
<div>
    <h2>医生管理</h2>
    <div class="toolbar">
        <el-button type="primary" @click="openAdd">添加医生</el-button>
        <el-select v-model="searchDeptId" placeholder="全部科室" clearable style="width:160px" @change="search">
            <el-option v-for="d in departments" :key="d.id" :label="d.name" :value="d.id"/>
        </el-select>
        <el-input v-model="keyword" placeholder="搜索姓名或擅长领域..." 
            style="width:300px" 
            clearable
            @input="search"/>
    </div>
    <el-table :data="tableData" border>
        <el-table-column prop="id" label="编号" width="80"/>
        <el-table-column prop="name" label="姓名">
            <template #default="{row}">
                <el-link type="primary" :underline="false" @click="showDetail(row)">{{row.name}}</el-link>
            </template>
        </el-table-column>
        <el-table-column prop="title" label="职称"/>
        <el-table-column prop="specialty" label="擅长领域"/>
        <el-table-column label="科室" width="120">
            <template #default="{row}">
                {{ departmentsMap[row.deptId] || '-' }}
            </template>
        </el-table-column>
        <el-table-column label="状态" width="100">
            <template #default="{row}">
                <el-tag :type="row.status===1?'success':'danger'">{{row.status===1?'正常':'已禁用'}}</el-tag>
            </template>
        </el-table-column>
        <el-table-column label="操作" width="200">
            <template #default="{row}">
                <el-button size="small" @click="edit(row)">编辑</el-button>
                <el-button size="small" :type="row.status===1?'danger':'success'"
                    @click="toggle(row.id)">{{row.status===1?'禁用':'启用'}}
                </el-button>
            </template>
        </el-table-column>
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
    <el-dialog v-model="showAdd" :title="editing?'编辑医生':'添加医生'" width="500px">
        <el-form :model="form">
            <el-form-item label="姓名">
                <el-input v-model="form.name"/>
            </el-form-item>
            <el-form-item label="用户名">
                <el-input v-model="form.username"/>
            </el-form-item>
            <el-form-item v-if="!editing" label="密码">
                <el-input v-model="form.password"/>
            </el-form-item>
            <el-form-item label="职称">
                <el-select v-model="form.title">
                    <el-option v-for="t in DOCTOR_TITLES" :key="t.value" :label="t.label" :value="t.value"/>
                </el-select>
            </el-form-item>
            <el-form-item label="科室">
                <el-select v-model="form.deptId" placeholder="请选择科室" style="width:100%">
                    <el-option
                        v-for="d in departments"
                        :key="d.id"
                        :label="d.name"
                        :value="d.id"
                    />
                </el-select>
            </el-form-item>
            <el-form-item label="性别">
                <el-radio-group v-model="form.gender">
                    <el-radio v-for="g in GENDER_OPTIONS" :key="g.value" :value="g.value">{{ g.label }}</el-radio>
                </el-radio-group>
            </el-form-item>
            <el-form-item label="擅长领域">
                <el-input v-model="form.specialty"/>
            </el-form-item>
        </el-form>
        <template #footer>
            <el-button @click="showAdd=false">取消</el-button>
            <el-button type="primary" @click="submit">保存</el-button>
        </template>
    </el-dialog>
    <el-dialog v-model="detailVisible" title="医生详情" width="600px">
        <div v-if="detailDoctor" v-loading="detailLoading">
            <el-descriptions :column="2" border>
                <el-descriptions-item label="姓名">{{ detailDoctor.name }}</el-descriptions-item>
                <el-descriptions-item label="职称">{{ detailDoctor.title }}</el-descriptions-item>
                <el-descriptions-item label="科室">{{ departmentsMap[detailDoctor.deptId] || '-' }}</el-descriptions-item>
                <el-descriptions-item label="性别">{{ detailDoctor.gender===1?'男':'女' }}</el-descriptions-item>
                <el-descriptions-item label="状态">
                    <el-tag :type="detailDoctor.status===1?'success':'danger'">{{detailDoctor.status===1?'正常':'已禁用'}}</el-tag>
                </el-descriptions-item>
                <el-descriptions-item label="用户名">{{ detailDoctor.username }}</el-descriptions-item>
                <el-descriptions-item label="擅长领域" :span="2">{{ detailDoctor.specialty || '-' }}</el-descriptions-item>
                <el-descriptions-item label="个人介绍" :span="2">{{ detailDoctor.intro || '-' }}</el-descriptions-item>
            </el-descriptions>
            <div class="detail-section-header">
                <h4>排班信息</h4>
                <el-pagination
                    v-model:current-page="detailPage"
                    v-model:page-size="detailPageSize"
                    :page-sizes="[10, 20, 50]"
                    :total="detailTotal"
                    layout="total, prev, pager, next, sizes"
                    size="small"
                    @current-change="loadDetailSchedules"
                    @size-change="loadDetailSchedules"
                />
            </div>
            <el-table :data="detailSchedules" border size="small">
                <el-table-column prop="scheduleDate" label="日期"/>
                <el-table-column prop="period" label="时段"/>
                <el-table-column prop="maxPatients" label="号源数" width="80"/>
                <el-table-column prop="reservedCount" label="已预约" width="80"/>
                <el-table-column label="状态" width="80">
                    <template #default="{row}">
                        <el-tag :type="row.status===1?'success':'info'" size="small">{{row.status===1?'启用':'停用'}}</el-tag>
                    </template>
                </el-table-column>
            </el-table>
            <el-empty v-if="!detailLoading && detailSchedules.length===0" description="暂无排班"/>
        </div>
    </el-dialog>
</div>
</template>

<script setup lang="ts">
import {ref,onMounted,computed} from "vue";
import {adminApi} from "@/api/admin";
import {ElMessage} from "element-plus";
import {DOCTOR_TITLES, GENDER_OPTIONS} from "@/constants/doctor";
import type {Doctor} from "@/types/doctor";

const tableData=ref([]),
    showAdd=ref(false),
    editing=ref<number|null>(null),
    form=ref({name:'',username:'',password:'',title:'主治医师',deptId:1,gender:1,specialty:''}),
    departments=ref([]),
    keyword=ref(''),
    searchDeptId=ref<number|null>(null),
    currentPage=ref(1),
    pageSize=ref(10),
    total=ref(0),
    detailVisible=ref(false),
    detailDoctor=ref<Doctor|null>(null),
    detailSchedules=ref([]),
    detailLoading=ref(false),
    detailPage=ref(1),
    detailPageSize=ref(10),
    detailTotal=ref(0);
    
async function loadDepartments(){
    const r=await adminApi.getDepartments({size:100});
    departments.value=r.data.records || []
}

const departmentsMap=computed(()=>{
    const map:Record<number,string>={};
    departments.value.forEach((d:any)=>{map[d.id]=d.name});
    return map;
});

async function load(){
    const r=await adminApi.getDoctors({
        page: currentPage.value,
        size: pageSize.value,
        keyword: keyword.value || undefined,
        deptId: searchDeptId.value || undefined
    });
    tableData.value=r.data.records || [];
    total.value=r.data.total || 0;
}

function search(){
    currentPage.value=1;
    load();
}

function openAdd(){
    editing.value=null;
    form.value={name:'',username:'',password:'',title:'主治医师',deptId:1,gender:1,specialty:''};
    showAdd.value=true
}

function edit(row:Doctor){
    editing.value=row.id;
    form.value={
        name:row.name,
        username:row.username,
        password:'',
        title:row.title,
        deptId:row.deptId,
        gender:row.gender,
        specialty:row.specialty
    };
    showAdd.value=true
}

async function submit(){
    if(editing.value)await adminApi.updateDoctor(editing.value,form.value);
    else await adminApi.addDoctor(form.value);
    ElMessage.success('保存成功');
    showAdd.value=false;
    editing.value=null;
    load()
}

async function toggle(id:number){
    await adminApi.toggleDoctorStatus(id);
    ElMessage.success('状态已切换');
    load()
}

async function showDetail(row:Doctor){
    detailDoctor.value=row;
    detailVisible.value=true;
    detailPage.value=1;
    detailPageSize.value=10;
    await loadDetailSchedules();
}

async function loadDetailSchedules(){
    if(!detailDoctor.value) return;
    detailLoading.value=true;
    try{
        const r=await adminApi.getSchedules({
            doctorId: detailDoctor.value.id,
            page: detailPage.value,
            size: detailPageSize.value
        });
        detailSchedules.value=r.data.records || [];
        detailTotal.value=r.data.total || 0;
    }finally{
        detailLoading.value=false
    }
}
onMounted(()=>{
    load();
    loadDepartments()
})

</script>

<style scoped>
.toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 16px;
}
.pagination-wrap {
  margin-top: 16px;
  display: flex;
  justify-content: flex-end;
}
.detail-section-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: 16px 0 8px;
}
.detail-section-header h4 {
  margin: 0;
}
</style>
