# =====================================================================
# 재사용 모듈: Spring Boot 앱 하나를 배포하는 데 필요한 리소스 묶음
# =====================================================================

# 앱의 모든 리소스를 격리해 담는 네임스페이스
resource "kubernetes_namespace" "this" {
  metadata { name = var.namespace }
}

# 비밀이 아닌 앱 설정. 키 이름이 그대로 컨테이너의 환경 변수 이름이 된다
resource "kubernetes_config_map" "this" {
  metadata {
    name      = "${var.app_name}-config"
    namespace = kubernetes_namespace.this.metadata[0].name
  }
  data = {
    APP_ENV     = var.namespace
    APP_VERSION = var.app_version
    APP_COLOR   = var.app_color

    # application.yml이 이 값들로 DB 접속 URL을 조립한다
    DB_HOST     = var.db_host
    DB_PORT     = tostring(var.db_port) # ConfigMap 값은 문자열이어야 한다
    DB_NAME     = var.db_name
    DB_USERNAME = var.db_username

    JPA_DDL_AUTO     = var.jpa_ddl_auto
    SEED_ADMIN_EMAIL = var.seed_admin_email
    SEED_USER_EMAIL  = var.seed_user_email
  }
}

# 비밀번호만 모은 Secret. ConfigMap과 분리해 접근 권한을 따로 관리할 수 있게 한다
resource "kubernetes_secret" "this" {
  metadata {
    name      = "${var.app_name}-secret"
    namespace = kubernetes_namespace.this.metadata[0].name
  }
  # base64 인코딩은 프로바이더가 처리하므로 평문 값을 그대로 넣는다
  data = {
    DB_PASSWORD         = var.db_password
    SEED_ADMIN_PASSWORD = var.seed_admin_password
    SEED_USER_PASSWORD  = var.seed_user_password
  }
}

# Spring Boot 앱 Pod를 replicas 개수만큼 실행한다
resource "kubernetes_deployment" "this" {
  metadata {
    name      = var.app_name
    namespace = kubernetes_namespace.this.metadata[0].name
    labels    = { app = var.app_name, managed_by = "terraform-module" }
  }
  spec {
    replicas = var.replicas
    selector { match_labels = { app = var.app_name } }
    template {
      metadata { labels = { app = var.app_name } }
      spec {
        container {
          name              = var.app_name
          image             = var.image
          image_pull_policy = "IfNotPresent"
          port { container_port = 8080 }

          # ConfigMap의 모든 항목을 환경 변수로 주입한다
          env_from {
            config_map_ref { name = kubernetes_config_map.this.metadata[0].name }
          }

          # Secret의 모든 항목(비밀번호)을 환경 변수로 주입한다
          env_from {
            secret_ref { name = kubernetes_secret.this.metadata[0].name }
          }

          # 이 검사를 통과한 Pod에만 Service가 트래픽을 보낸다
          readiness_probe {
            http_get {
              path = "/actuator/health"
              port = 8080
            }
            initial_delay_seconds = 10
            period_seconds        = 5
          }
        }
      }
    }
  }
}

# 앱 Pod들을 하나의 주소로 묶는 내부 Service (80 -> 8080)
resource "kubernetes_service" "this" {
  metadata {
    name      = "${var.app_name}-svc"
    namespace = kubernetes_namespace.this.metadata[0].name
  }
  spec {
    type     = "ClusterIP"
    selector = { app = var.app_name }
    port {
      port        = 80
      target_port = 8080
    }
  }
}

# ingress_host로 들어온 요청을 앱 Service로 전달한다 (nginx Ingress Controller 필요)
resource "kubernetes_ingress_v1" "this" {
  metadata {
    name      = "${var.app_name}-ingress"
    namespace = kubernetes_namespace.this.metadata[0].name
  }
  spec {
    ingress_class_name = "nginx"
    rule {
      host = var.ingress_host
      http {
        path {
          path      = "/"
          path_type = "Prefix"
          backend {
            service {
              name = kubernetes_service.this.metadata[0].name
              port { number = 80 }
            }
          }
        }
      }
    }
  }
}
