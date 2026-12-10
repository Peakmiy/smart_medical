<template>
<div>
  <h2>个人信息</h2>
  <el-form :model="form" label-width="120px">
    <el-form-item label="姓名">
      <el-input v-model="form.name"/>
    </el-form-item>
    <el-form-item label="职称">
    <el-input v-model="form.title"/>
  </el-form-item>
  <el-form-item label="擅长领域">
    <el-input v-model="form.specialty" type="textarea"/>
  </el-form-item>
  <el-form-item label="个人简介">
    <el-input v-model="form.intro" type="textarea"/>
  </el-form-item>
  <el-form-item>
    <el-button type="primary" @click="save">保存</el-button>
  </el-form-item>
</el-form>
</div>
</template>

<script setup lang="ts">
import {ref,onMounted} from 'vue'
import {doctorApi} from '@/api/doctor'
import {ElMessage} from 'element-plus'
const form=ref({name:'',title:'',specialty:'',intro:''})
async function load(){
  const r=await doctorApi.getProfile()
  Object.assign(form.value,{name:r.data.name,title:r.data.title,specialty:r.data.specialty,intro:r.data.intro})
}
async function save(){
  await doctorApi.updateProfile(form.value)
  ElMessage.success('保存成功')
}
onMounted(load)
</script>
