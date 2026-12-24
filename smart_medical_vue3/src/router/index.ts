import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { getRoleByPath, getAuthByPath, clearAuthByPath } from '@/utils/auth'

function loginPathByPath(path: string) {
  if (path.startsWith('/doctor')) return '/doctor/login'
  if (path.startsWith('/admin')) return '/admin/login'
  return '/patient/login'
}

const routes: RouteRecordRaw[] = [
  { path: "/patient/login", name: "PatientLogin", component: () => import("@/views/patient/Login.vue"), meta: { guest: true, role: 'PATIENT' } },
  { path: "/patient/register", name: "PatientRegister", component: () => import("@/views/patient/Register.vue"), meta: { guest: true, role: 'PATIENT' } },
  {
    path: "/patient", component: () => import("@/layouts/PatientLayout.vue"),
    children: [
      { path: "home", name: "PatientHome", component: () => import("@/views/patient/Home.vue"), meta: { requiresAuth: true, role: "PATIENT", title: "首页" } },
      { path: "departments", name: "Departments", component: () => import("@/views/patient/Departments.vue"), meta: { requiresAuth: true, role: "PATIENT", title: "科室列表" } },
      { path: "doctors/:deptId", name: "DoctorsByDept", component: () => import("@/views/patient/Doctors.vue"), meta: { requiresAuth: true, role: "PATIENT", title: "医生列表" } },
      { path: "doctor/:id", name: "DoctorDetail", component: () => import("@/views/patient/DoctorDetail.vue"), meta: { requiresAuth: true, role: "PATIENT", title: "医生详情" } },
      { path: "appointment", name: "Appointment", component: () => import("@/views/patient/Appointment.vue"), meta: { requiresAuth: true, role: "PATIENT", title: "预约挂号" } },
      { path: "appointments", name: "MyAppointments", component: () => import("@/views/patient/MyAppointments.vue"), meta: { requiresAuth: true, role: "PATIENT", title: "我的预约" } },
      { path: "consultation/:id", name: "Consultation", component: () => import("@/views/patient/Consultation.vue"), meta: { requiresAuth: true, role: "PATIENT", title: "在线问诊" } },
      { path: "ai-triage", name: "AiTriage", component: () => import("@/views/patient/AiTriage.vue"), meta: { requiresAuth: true, role: "PATIENT", title: "AI导诊" } },
      { path: "records", name: "MyRecords", component: () => import("@/views/patient/MyRecords.vue"), meta: { requiresAuth: true, role: "PATIENT", title: "就诊记录" } },
      { path: "record/:appointmentId", name: "RecordDetail", component: () => import("@/views/patient/RecordDetail.vue"), meta: { requiresAuth: true, role: "PATIENT", title: "病历详情" } },
      { path: "profile", name: "PatientProfile", component: () => import("@/views/patient/Profile.vue"), meta: { requiresAuth: true, role: "PATIENT", title: "我的" } },
    ]
  },
  { path: "/doctor/login", name: "DoctorLogin", component: () => import("@/views/doctor/Login.vue"), meta: { guest: true, role: 'DOCTOR' } },
  {
    path: "/doctor", component: () => import("@/layouts/DoctorLayout.vue"),
    children: [
      { path: "dashboard", name: "DoctorDashboard", component: () => import("@/views/doctor/Dashboard.vue"), meta: { requiresAuth: true, role: "DOCTOR", title: "医生工作台" } },
      { path: "schedules", name: "DoctorSchedules", component: () => import("@/views/doctor/Schedules.vue"), meta: { requiresAuth: true, role: "DOCTOR", title: "排班管理" } },
      { path: "appointments", name: "DoctorAppointments", component: () => import("@/views/doctor/Appointments.vue"), meta: { requiresAuth: true, role: "DOCTOR", title: "预约管理" } },
      { path: "consultations", name: "DoctorConsultations", component: () => import("@/views/doctor/Consultations.vue"), meta: { requiresAuth: true, role: "DOCTOR", title: "问诊管理" } },
      { path: "consultation/:id", name: "DoctorConsultation", component: () => import("@/views/doctor/ConsultationChat.vue"), meta: { requiresAuth: true, role: "DOCTOR", title: "问诊详情" } },
      { path: "profile", name: "DoctorProfile", component: () => import("@/views/doctor/Profile.vue"), meta: { requiresAuth: true, role: "DOCTOR", title: "个人信息" } },
    ]
  },
  { path: "/admin/login", name: "AdminLogin", component: () => import("@/views/admin/Login.vue"), meta: { guest: true, role: 'ADMIN' } },
  {
    path: "/admin", component: () => import("@/layouts/AdminLayout.vue"),
    children: [
      { path: "dashboard", name: "AdminDashboard", component: () => import("@/views/admin/Dashboard.vue"), meta: { requiresAuth: true, role: "ADMIN", title: "仪表盘" } },
      { path: "departments", name: "AdminDepartments", component: () => import("@/views/admin/Departments.vue"), meta: { requiresAuth: true, role: "ADMIN", title: "科室管理" } },
      { path: "doctors", name: "AdminDoctors", component: () => import("@/views/admin/Doctors.vue"), meta: { requiresAuth: true, role: "ADMIN", title: "医生管理" } },
      { path: "patients", name: "AdminPatients", component: () => import("@/views/admin/Patients.vue"), meta: { requiresAuth: true, role: "ADMIN", title: "患者管理" } },
      { path: "medicines", name: "AdminMedicines", component: () => import("@/views/admin/Medicines.vue"), meta: { requiresAuth: true, role: "ADMIN", title: "药品管理" } },
      { path: "pharmacy", name: "AdminPharmacy", component: () => import("@/views/admin/Pharmacy.vue"), meta: { requiresAuth: true, role: "ADMIN", title: "药房发药" } },
      { path: "schedules", name: "AdminSchedules", component: () => import("@/views/admin/Schedules.vue"), meta: { requiresAuth: true, role: "ADMIN", title: "排班管理" } },
      { path: "knowledge", name: "AdminKnowledge", component: () => import("@/views/admin/Knowledge.vue"), meta: { requiresAuth: true, role: "ADMIN", title: "知识库管理" } },
      { path: "statistics", name: "AdminStatistics", component: () => import("@/views/admin/Statistics.vue"), meta: { requiresAuth: true, role: "ADMIN", title: "数据统计" } },
    ]
  },
  { path: "/", redirect: "/patient/login" },
  { path: "/:pathMatch(.*)*", redirect: "/patient/login" }
]

const router = createRouter({ history: createWebHistory(), routes })

router.beforeEach((to, _from, next) => {
  const expectedRole = (to.meta.role as string) || getRoleByPath(to.path)
  const { token, userRole } = getAuthByPath(to.path)
  const isLoggedIn = !!token

  console.log(`[RouterGuard] to=${to.path} | expectedRole=${expectedRole} | userRole=${userRole} | hasToken=${isLoggedIn}`)

  // 已登录用户访问当前角色的登录/注册页时，直接跳回对应工作台，避免误清登录态
  if (to.meta.guest && isLoggedIn && userRole === expectedRole) {
    const home = expectedRole === 'DOCTOR'
      ? '/doctor/dashboard'
      : expectedRole === 'ADMIN'
        ? '/admin/dashboard'
        : '/patient/home'
    return next(home)
  }

  // 需要登录的页面
  if (to.meta.requiresAuth) {
    if (!isLoggedIn) {
      console.log(`[RouterGuard] redirect to ${loginPathByPath(to.path)}: token missing`)
      return next(loginPathByPath(to.path))
    }
    if (to.meta.role && to.meta.role !== userRole) {
      // 角色不符，只清理当前角色自己的登录状态
      console.log(`[RouterGuard] redirect to ${loginPathByPath(to.path)}: role mismatch (expected=${to.meta.role}, actual=${userRole})`)
      clearAuthByPath(to.path)
      return next(loginPathByPath(to.path))
    }
  }

  next()
})

export default router
