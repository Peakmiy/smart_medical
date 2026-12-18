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
        <el-table-column label="头像" width="76" align="center">
            <template #default="{row}">
                <UserAvatar
                    :src="row.avatar"
                    :text="(row.name || '医').charAt(0)"
                    :size="36"
                    shape="rounded"
                    :radius="10"
                />
            </template>
        </el-table-column>
        <el-table-column prop="name" label="姓名">
            <template #default="{row}">
                <el-link type="primary" :underline="false" @click="showDetail(row)">{{row.name}}</el-link>
            </template>
        </el-table-column>
        <el-table-column prop="title" label="职称" width="120"/>
        <el-table-column label="挂号费" width="115" align="center">
            <template #default="{row}">
                <el-tag v-if="isFreeFee(resolveDoctorFee(row, titleDefaultFees, fallbackFee))" type="success" effect="light" size="small">
                    免费义诊
                </el-tag>
                <span v-else class="fee-text">{{ formatMoney(resolveDoctorFee(row, titleDefaultFees, fallbackFee)) }}</span>
            </template>
        </el-table-column>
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
    <el-dialog v-model="showAdd" :title="editing?'编辑医生':'添加医生'" width="500px" append-to-body>
        <el-form :model="form" label-width="80px">
            <el-form-item label="头像">
                <AvatarUploader
                    v-model="form.avatar"
                    shape="rounded"
                    :radius="14"
                    :size="64"
                    :fallback-text="(form.name || '医').charAt(0)"
                />
            </el-form-item>
            <el-form-item label="姓名">
                <el-input v-model="form.name"/>
            </el-form-item>
            <el-form-item label="用户名">
                <el-input v-model="form.username"/>
            </el-form-item>
            <el-form-item :label="editing ? '新密码' : '密码'">
                <el-input
                    v-model="form.password"
                    type="password"
                    show-password
                    autocomplete="new-password"
                    :placeholder="editing ? '留空则不修改原密码（不少于6位）' : '请设置初始登录密码（不少于6位）'"
                />
            </el-form-item>
            <el-form-item label="职称">
                <el-select v-model="form.title" style="width:100%" @change="onTitleChange">
                    <el-option v-for="t in DOCTOR_TITLES" :key="t.value" :label="t.label" :value="t.value"/>
                </el-select>
            </el-form-item>
            <el-form-item label="挂号费">
                <div class="fee-input-wrap">
                    <el-input-number
                        v-model="form.consultationFee"
                        :min="0"
                        :max="99999.99"
                        :precision="2"
                        :step="5"
                        controls-position="right"
                        style="width:180px"
                    />
                    <span class="fee-unit">元</span>
                    <el-button link type="primary" size="small" @click="applyDefaultFee">
                        恢复职称默认价（{{ formatMoney(resolveTitleDefaultFee(form.title, titleDefaultFees, fallbackFee)) }}）
                    </el-button>
                </div>
                <div class="fee-hint">切换职称时将自动带出对应默认价，可手动调整；设为 0.00 元即为免费义诊号</div>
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
    <el-dialog v-model="detailVisible" title="医生详情" width="600px" append-to-body>
        <div v-if="detailDoctor">
            <div class="detail-head">
                <UserAvatar
                    :src="detailDoctor.avatar"
                    :text="(detailDoctor.name || '医').charAt(0)"
                    :size="60"
                    shape="rounded"
                    :radius="16"
                />
                <div class="detail-head-meta">
                    <div class="detail-name">{{ detailDoctor.name }}</div>
                    <div class="detail-sub">{{ detailDoctor.title || '执业医师' }} · {{ departmentsMap[detailDoctor.deptId] || '-' }}</div>
                </div>
            </div>
            <el-descriptions :column="2" border>
                <el-descriptions-item label="姓名">{{ detailDoctor.name }}</el-descriptions-item>
                <el-descriptions-item label="职称">{{ detailDoctor.title }}</el-descriptions-item>
                <el-descriptions-item label="挂号费">
                    {{ formatFeeLabel(resolveDoctorFee(detailDoctor, titleDefaultFees, fallbackFee)) }}
                </el-descriptions-item>
                <el-descriptions-item label="科室">{{ departmentsMap[detailDoctor.deptId] || '-' }}</el-descriptions-item>
                <el-descriptions-item label="性别">{{ detailDoctor.gender===1?'男':'女' }}</el-descriptions-item>
                <el-descriptions-item label="状态">
                    <el-tag :type="detailDoctor.status===1?'success':'danger'">{{detailDoctor.status===1?'正常':'已禁用'}}</el-tag>
                </el-descriptions-item>
                <el-descriptions-item label="用户名">{{ detailDoctor.username }}</el-descriptions-item>
                <el-descriptions-item label="擅长领域" :span="2">{{ detailDoctor.specialty || '-' }}</el-descriptions-item>
                <el-descriptions-item label="个人介绍" :span="2">{{ detailDoctor.intro || '-' }}</el-descriptions-item>
            </el-descriptions>
        </div>
    </el-dialog>
</div>
</template>

<script setup lang="ts">
import {ref,onMounted,computed} from "vue";
import {showApiError} from "@/api";
import {adminApi} from "@/api/admin";
import {ElMessage, ElMessageBox} from "element-plus";
import {DOCTOR_TITLES, GENDER_OPTIONS} from "@/constants/doctor";
import type {Doctor} from "@/types/doctor";
import UserAvatar from "@/components/UserAvatar.vue";
import AvatarUploader from "@/components/AvatarUploader.vue";
import {
    DEFAULT_FALLBACK_FEE,
    DEFAULT_TITLE_FEES,
    formatFeeLabel,
    formatMoney,
    isFreeFee,
    resolveDoctorFee,
    resolveTitleDefaultFee
} from "@/utils/payment";

const tableData=ref([]),
    showAdd=ref(false),
    editing=ref<number|null>(null),
    titleDefaultFees=ref<Record<string, number>>({...DEFAULT_TITLE_FEES}),
    fallbackFee=ref<number>(DEFAULT_FALLBACK_FEE),
    form=ref({name:'',username:'',password:'',title:'主治医师',consultationFee:15,deptId:1,gender:1,specialty:'',avatar:''}),
    departments=ref<{ id: number; name: string }[]>([]),
    keyword=ref(''),
    searchDeptId=ref<number|null>(null),
    currentPage=ref(1),
    pageSize=ref(10),
    total=ref(0),
    detailVisible=ref(false),
    detailDoctor=ref<Doctor|null>(null);
    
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

async function loadAppointmentConfig(){
    try {
        const r = await adminApi.getAppointmentConfig();
        if (r.data?.titleDefaultFees && typeof r.data.titleDefaultFees === 'object') {
            const next: Record<string, number> = { ...DEFAULT_TITLE_FEES };
            Object.entries(r.data.titleDefaultFees).forEach(([k, v]) => {
                const n = Number(v);
                if (Number.isFinite(n) && n >= 0) next[k] = Number(n.toFixed(2));
            });
            titleDefaultFees.value = next;
        }
        const fb = Number(r.data?.fallbackFee);
        if (Number.isFinite(fb) && fb >= 0) {
            fallbackFee.value = Number(fb.toFixed(2));
        }
    } catch {
        // 保留默认三档配置
    }
}

function onTitleChange(newTitle: string){
    form.value.consultationFee = resolveTitleDefaultFee(newTitle, titleDefaultFees.value, fallbackFee.value);
}

function applyDefaultFee(){
    form.value.consultationFee = resolveTitleDefaultFee(form.value.title, titleDefaultFees.value, fallbackFee.value);
}

function openAdd(){
    editing.value=null;
    const defaultTitle = '主治医师';
    form.value={
        name:'',
        username:'',
        password:'',
        title:defaultTitle,
        consultationFee:resolveTitleDefaultFee(defaultTitle, titleDefaultFees.value, fallbackFee.value),
        deptId:1,
        gender:1,
        specialty:'',
        avatar:''
    };
    showAdd.value=true
}

function edit(row:Doctor){
    editing.value=row.id;
    form.value={
        name:row.name,
        username:row.username,
        password:'',
        title:row.title,
        consultationFee:resolveDoctorFee(row, titleDefaultFees.value, fallbackFee.value),
        deptId:row.deptId,
        gender:row.gender,
        specialty:row.specialty,
        avatar:row.avatar || ''
    };
    showAdd.value=true
}

async function submit(){
    if(!form.value.name?.trim() || !form.value.username?.trim()){
        ElMessage.warning('请填写医生姓名和登录账号');
        return;
    }
    const trimmedPassword = form.value.password?.trim() || '';
    if(!editing.value && !trimmedPassword){
        ElMessage.warning('请设置初始登录密码');
        return;
    }
    if(trimmedPassword && trimmedPassword.length < 6){
        ElMessage.warning('密码长度不能少于 6 位');
        return;
    }
    const payload: Record<string, any> = {
        ...form.value,
        name: form.value.name.trim(),
        username: form.value.username.trim()
    };
    if (trimmedPassword) {
        payload.password = trimmedPassword;
    } else {
        delete payload.password;
    }
    try {
        if(editing.value) await adminApi.updateDoctor(editing.value, payload);
        else await adminApi.addDoctor(payload);
        ElMessage.success(editing.value && trimmedPassword ? '保存成功，医生密码已更新' : '保存成功');
        showAdd.value=false;
        editing.value=null;
        load()
    } catch (e: any) {
        showApiError(e, '保存失败')
    }
}

async function toggle(id:number){
    try {
        await ElMessageBox.confirm('确定切换该医生账号的启用/停用状态吗？', '状态确认', {
            confirmButtonText: '确认',
            cancelButtonText: '取消',
            type: 'warning'
        })
        await adminApi.toggleDoctorStatus(id);
        ElMessage.success('状态已切换');
        load()
    } catch (e: any) {
        if (e !== 'cancel' && e !== 'close') {
            showApiError(e, '操作失败')
        }
    }
}

function showDetail(row:Doctor){
    detailDoctor.value=row;
    detailVisible.value=true;
}
onMounted(()=>{
    loadAppointmentConfig();
    load();
    loadDepartments()
})

</script>

<style scoped>
h2 {
  margin-bottom: 16px;
}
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
.detail-head {
  display: flex;
  align-items: center;
  gap: 14px;
  margin-bottom: 16px;
}
.detail-name {
  font-size: 18px;
  font-weight: 700;
  color: var(--sm-text);
}
.detail-sub {
  margin-top: 4px;
  font-size: 13px;
  color: var(--sm-text-muted);
}
.fee-text {
  font-weight: 700;
  color: #b45309;
  font-family: var(--sm-font-mono, monospace);
}
.fee-input-wrap {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}
.fee-unit {
  font-size: 13px;
  color: var(--sm-text-secondary);
}
.fee-hint {
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.45;
  color: var(--sm-text-muted);
}
</style>
