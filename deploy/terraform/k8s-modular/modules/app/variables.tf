# =====================================================================
# 모듈 입력 변수: 이 모듈을 호출하는 쪽(루트 main.tf)이 값을 넘겨준다
# =====================================================================

# --- 배포 기본 정보 ---
variable "namespace" {
  description = "리소스를 만들 네임스페이스 (APP_ENV 값으로도 사용)"
  type        = string
}

variable "app_name" {
  description = "앱 이름. 모든 리소스 이름의 접두어가 된다"
  type        = string
  default     = "my-app"
}

variable "image" {
  description = "컨테이너 이미지 (minikube 안에 있어야 한다)"
  type        = string
  default     = "my-app:v1"
}

variable "replicas" {
  description = "실행할 Pod 개수"
  type        = number
  default     = 2
}

variable "app_version" {
  description = "배포 버전 표시 (APP_VERSION)"
  type        = string
  default     = "v1"
}

variable "app_color" {
  description = "블루-그린 배포 구분용 색상 (APP_COLOR)"
  type        = string
  default     = "blue"
}

variable "ingress_host" {
  description = "Ingress가 받을 호스트 이름"
  type        = string
}

# --- DB 접속 정보 ---
# minikube의 Pod에서 내 PC를 가리킬 때는 host.minikube.internal을 쓴다
variable "db_host" {
  description = "MySQL 주소 (DB_HOST)"
  type        = string
  default     = "host.minikube.internal"
}

variable "db_port" {
  description = "MySQL 포트 (DB_PORT)"
  type        = number
  default     = 3306
}

variable "db_name" {
  description = "앱이 사용할 데이터베이스 이름 (DB_NAME)"
  type        = string
  default     = "reservation"
}

variable "db_username" {
  description = "MySQL 접속 계정 (DB_USERNAME)"
  type        = string
  default     = "root"
}

# 비밀번호는 기본값을 두지 않아, 값을 빠뜨리면 배포 전에 오류로 알 수 있다
variable "db_password" {
  description = "MySQL 접속 비밀번호 (DB_PASSWORD)"
  type        = string
  sensitive   = true
}

# --- JPA ---
variable "jpa_ddl_auto" {
  description = "JPA 테이블 생성 방식 (JPA_DDL_AUTO)"
  type        = string
  default     = "update"
}

# --- 초기 계정 (seedDataRunner가 앱 시작 시 생성) ---
variable "seed_admin_email" {
  description = "초기 관리자 계정 이메일 (SEED_ADMIN_EMAIL)"
  type        = string
  default     = "admin@example.com"
}

variable "seed_admin_password" {
  description = "초기 관리자 계정 비밀번호 (SEED_ADMIN_PASSWORD)"
  type        = string
  sensitive   = true
}

variable "seed_user_email" {
  description = "초기 일반 사용자 계정 이메일 (SEED_USER_EMAIL)"
  type        = string
  default     = "user@example.com"
}

variable "seed_user_password" {
  description = "초기 일반 사용자 계정 비밀번호 (SEED_USER_PASSWORD)"
  type        = string
  sensitive   = true
}
