<template>
<div>
    <h2>药品管理</h2>
    <div class="toolbar">
        <el-button type="primary" 
            @click="showForm=true;
            editing=null;
            form={name:'',specification:'',manufacturer:'',referencePrice:0}">添加药品
        </el-button>
        <el-input v-model="keyword" placeholder="搜索药品名称..." style="width:300px" clearable @input="search"/>
    </div>
    <el-table :data="tableData" border>
        <el-table-column prop="id" label="编号" width="80"/>
        <el-table-column prop="name" label="药品名称"/>
        <el-table-column prop="specification" label="规格"/>
        <el-table-column prop="manufacturer" label="生产厂家"/>
        <el-table-column prop="referencePrice" label="参考价格"/>
        <el-table-column label="操作" width="160">
            <template #default="{row}">
                <el-button size="small" @click="edit(row)">编辑</el-button>
                <el-button size="small" type="danger" @click="del(row.id)">删除</el-button>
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
    <el-dialog v-model="showForm" :title="editing?'编辑药品':'添加药品'" width="440px" append-to-body>
        <el-form :model="form" label-width="80px">
            <el-form-item label="药品名称">
                <el-input v-model="form.name"/>
            </el-form-item>
            <el-form-item label="规格">
                <el-input v-model="form.specification"/>
            </el-form-item>
            <el-form-item label="生产厂家">
                <el-input v-model="form.manufacturer"/>
            </el-form-item>
            <el-form-item label="参考价格">
                <el-input-number v-model="form.referencePrice"/>
            </el-form-item>
        </el-form>
        <template #footer>
            <el-button @click="showForm=false">取消</el-button>
            <el-button type="primary" @click="submit">保存</el-button>
        </template>
    </el-dialog>
</div>
</template>

<script setup lang="ts">
import {ref,onMounted} from "vue";
import {showApiError} from "@/api";
import {adminApi} from "@/api/admin";
import {ElMessage, ElMessageBox} from "element-plus";
const tableData=ref([]),
    showForm=ref(false),
    editing=ref<number|null>(null),
    form=ref({name:'',specification:'',manufacturer:'',referencePrice:0}),
    keyword=ref(''),
    currentPage=ref(1),
    pageSize=ref(10),
    total=ref(0);
    
async function load(){
    const r=await adminApi.getMedicines({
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

function edit(row:any){
    editing.value=row.id;
    form.value={
        name:row.name,
        specification:row.specification,
        manufacturer:row.manufacturer,
        referencePrice:row.referencePrice
    };
    showForm.value=true
}

async function submit(){
    if(!form.value.name?.trim()){
        ElMessage.warning('请输入药品名称');
        return;
    }
    try {
        if(editing.value)await adminApi.updateMedicine(editing.value,form.value);
        else await adminApi.addMedicine(form.value);
        ElMessage.success('保存成功');
        showForm.value=false;
        load()
    } catch (e: any) {
        showApiError(e, '保存失败')
    }
}

async function del(id:number){
    try {
        await ElMessageBox.confirm('确定要删除该药品吗？', '删除确认', {
            confirmButtonText: '确认删除',
            cancelButtonText: '取消',
            type: 'warning'
        })
        await adminApi.deleteMedicine(id);
        ElMessage.success('删除成功');
        load()
    } catch (e: any) {
        if (e !== 'cancel' && e !== 'close') {
            showApiError(e, '删除失败')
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
</style>
