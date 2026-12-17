<template>
<div>
    <h2>患者管理</h2>
    <div class="toolbar">
        <el-input v-model="keyword" placeholder="搜索手机号或姓名..." 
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
                    :text="getPatientAvatarText(formatPatientDisplayName(row.name, row.phone), !!String(row.name || '').trim())"
                    :size="34"
                />
            </template>
        </el-table-column>
        <el-table-column prop="name" label="姓名">
            <template #default="{row}">{{ row.name || '-' }}</template>
        </el-table-column>
        <el-table-column prop="phone" label="手机号" min-width="130"/>
        <el-table-column label="身份证号" min-width="180">
            <template #default="{row}">
                <span class="idcard-cell">{{ row.idCard || '-' }}</span>
            </template>
        </el-table-column>
        <el-table-column prop="gender" label="性别" width="80">
            <template #default="{row}">{{row.gender===1?'男':row.gender===2?'女':'未知'}}</template>
        </el-table-column><el-table-column prop="age" label="年龄" width="80"/>
        <el-table-column label="状态" width="100">
            <template #default="{row}">
                <el-tag :type="row.status===1?'success':'danger'">{{row.status===1?'正常':'已禁用'}}</el-tag>
            </template>
        </el-table-column>
        <el-table-column label="操作" width="100">
            <template #default="{row}">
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
</div>
</template>

<script setup lang="ts">
import {ref,onMounted} from "vue";
import {showApiError} from "@/api";
import {adminApi} from "@/api/admin";
import {ElMessage, ElMessageBox} from "element-plus";
import UserAvatar from "@/components/UserAvatar.vue";
import {formatPatientDisplayName, getPatientAvatarText} from "@/utils/userDisplay";
const tableData=ref([]),
    keyword=ref(''),
    currentPage=ref(1),
    pageSize=ref(10),
    total=ref(0);

async function load(){
    const r=await adminApi.getPatients({
        page: currentPage.value,
        size: pageSize.value,
        keyword: keyword.value || undefined
    });
    tableData.value=r.data.records || [];
    total.value=r.data.total || 0;
}

function search(){
    currentPage.value=1;
    load();
}

async function toggle(id:number){
    try {
        await ElMessageBox.confirm('确定切换该患者账号的启用/禁用状态吗？', '状态确认', {
            confirmButtonText: '确认',
            cancelButtonText: '取消',
            type: 'warning'
        })
        await adminApi.togglePatientStatus(id);
        ElMessage.success('状态已切换');
        load()
    } catch (e: any) {
        if (e !== 'cancel' && e !== 'close') {
            showApiError(e, '操作失败')
        }
    }
}
onMounted(()=>load())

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
.idcard-cell {
  font-family: var(--sm-font-mono);
  font-size: 13px;
}
</style>
