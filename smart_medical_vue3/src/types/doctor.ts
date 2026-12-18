export interface Doctor {
  id: number;
  name: string;
  username: string;
  title: string;
  consultationFee?: number;
  deptId: number;
  gender: number;
  specialty: string;
  intro?: string;
  avatar?: string;
  createTime?: string;
  status: number;
  password?: string;
}
