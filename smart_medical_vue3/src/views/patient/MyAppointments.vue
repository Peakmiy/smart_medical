<template>
<div class="appointments-page sm-fade-up">
  <div class="page-top">
    <h1 class="page-title">我的预约</h1>
    <p class="page-desc">查看和管理您的就诊预约</p>
  </div>

  <van-tabs v-model:active="tab" class="appoint-tabs" sticky offset-top="46" @change="onTabChange">
    <van-tab title="全部"/>
    <van-tab title="待支付"/>
    <van-tab title="已支付"/>
  </van-tabs>

  <div v-if="list.length" class="appoint-list">
    <div v-for="a in list" :key="a.id" class="sm-appointment-card">
      <div class="header">
        <span class="title">预约 #{{a.id}}</span>
        <span class="sm-badge" :class="statusClass(a.status)">{{ statusText(a.status) }}</span>
      </div>
      <div class="meta">
        <span><van-icon name="calendar-o" /> {{a.appointmentDate}} {{a.period}}</span>
        <span>
          <van-icon name="user-o" />
          {{ shortDoctorName(a.doctorName) }}
          <span v-if="a.departmentName" class="dept-tag">{{ a.departmentName }}</span>
        </span>
      </div>
      <div class="actions">
        <van-button v-if="a.status==='UNPAID'" size="small" type="primary" @click="doPay(a.id)">立即支付</van-button>
        <van-button v-if="a.status==='UNPAID'" size="small" plain hairline type="danger" @click="doCancel(a.id)">取消</van-button>
        <van-button v-if="a.status==='PAID'||a.status==='IN_PROGRESS'" size="small" type="primary" @click="$router.push('/patient/consultation/'+a.id)">咨询</van-button>
        <van-button v-if="a.status==='COMPLETED'" size="small" plain type="primary" @click="$router.push('/patient/record/'+a.id)">查看病历</van-button>
      </div>
    </div>
  </div>
  <van-empty v-else description="暂无预约记录" image="search" class="empty-state"/>

  <div class="pagination-wrap">
    <el-pagination
      v-model:current-page="currentPage"
      v-model:page-size="pageSize"
      :page-sizes="[3, 5, 10]"
      :total="total"
      small
      layout="total, sizes, prev, pager, next, jumper"
      @size-change="load"
      @current-change="load"
    />
  </div>
</div>
</template>

<script setup lang="ts">
import {ref,watch,onMounted} from "vue";
import {patientApi} from "@/api/patient";
import {showToast} from "vant";

const tab=ref(0),list=ref([]);
const currentPage=ref(1);
const pageSize=ref(3);
const total=ref(0);
const loading=ref(false);

function statusText(status: string){
    const map: Record<string,string> = {
        UNPAID: '待支付',
        PAID: '已支付',
        IN_PROGRESS: '就诊中',
        COMPLETED: '已完成',
        CANCELLED: '已取消'
    }
    return map[status] || status
}

function statusClass(status: string){
    if(status==='UNPAID') return 'sm-badge-warning'
    if(status==='PAID' || status==='IN_PROGRESS') return 'sm-badge-primary'
    if(status==='COMPLETED') return 'sm-badge-success'
    return 'sm-badge-danger'
}

function shortDoctorName(name: string | null | undefined){
    if(!name) return '医生';
    // 取第一个字符（中文姓氏），后接"医生"
    const first = String(name).trim().charAt(0);
    return first ? `${first}医生` : '医生';
}

async function load(){
    loading.value = true;
    try{
        // "已支付" tab 需要包含 PAID、IN_PROGRESS、COMPLETED 三种状态
        let s = "";
        if(tab.value === 1) s = "UNPAID";
        const r=await patientApi.getAppointments({
            status: s,
            page: currentPage.value,
            size: pageSize.value
        });
        let records = r.data.records || [];
        if(tab.value === 2) {
            records = records.filter((a: any) =>
                a.status !== 'UNPAID' && a.status !== 'CANCELLED'
            );
        }
        list.value = records;
        // 已支付 tab 仍使用全量分页记录数判断是否需要分页器
        total.value = tab.value === 2 ? (r.data.total || records.length) : (r.data.total || 0);
    } finally {
        loading.value = false;
    }
}

function onTabChange(){
    currentPage.value = 1;
    load();
}

async function doPay(id:number){
    try{
        await patientApi.payAppointment(id);
        showToast("支付成功");
        load()
    }catch(e:any){
        showToast(e.response?.data?.message||"支付失败")
    }
}
async function doCancel(id:number){
    try{
        await patientApi.cancelAppointment(id);
        showToast("已取消");
        load()
    }catch(e:any){
        showToast(e.response?.data?.message||"取消失败")
    }
}
onMounted(load);
watch(tab,onTabChange)
</script>

<style scoped>
.appointments-page {
  padding-bottom: 20px;
}

.page-top {
  margin-bottom: 16px;
}

.page-title {
  font-size: 22px;
  font-weight: 700;
  color: var(--sm-text);
  margin-bottom: 4px;
}

.page-desc {
  font-size: 13px;
  color: var(--sm-text-muted);
}

.appoint-tabs {
  margin-bottom: 12px;
}

.appoint-list {
  padding: 0 2px;
}

.sm-appointment-card .meta span {
  display: flex;
  align-items: center;
  gap: 6px;
}

.dept-tag {
  display: inline-block;
  margin-left: 8px;
  padding: 1px 8px;
  font-size: 12px;
  background: rgba(10, 79, 92, 0.08);
  color: var(--sm-primary);
  border-radius: 10px;
}

.empty-state {
  margin-top: 40px;
}

.pagination-wrap {
  display: flex;
  justify-content: center;
  margin-top: 18px;
  padding: 12px 8px 20px;
  overflow-x: auto;
}
</style>