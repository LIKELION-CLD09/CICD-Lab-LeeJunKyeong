# =====================================================================
# 루트 입력 변수. 비밀번호 값은 같은 폴더의 terraform.tfvars에서 읽는다
# =====================================================================

variable "app_name" {
  description = "앱 이름"
  type        = string
  default     = "my-app"
}

variable "image" {
  description = "컨테이너 이미지"
  type        = string
  default     = "my-app:v1"
}

variable "replicas" {
  description = "실행할 Pod 개수"
  type        = number
  default     = 2
}

# --- 비밀번호 ---
# 기본값을 두지 않아 코드에 남지 않게 하고, sensitive로 화면 출력도 막는다
variable "db_password" {
  description = "MySQL 접속 비밀번호"
  type        = string
  sensitive   = true
}

variable "seed_admin_password" {
  description = "초기 관리자 계정 비밀번호"
  type        = string
  sensitive   = true
}

variable "seed_user_password" {
  description = "초기 일반 사용자 계정 비밀번호"
  type        = string
  sensitive   = true
}
