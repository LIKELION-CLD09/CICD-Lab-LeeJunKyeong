# 현재 workspace 이름(dev, prod 등)에 따라 달라지는 값
locals {
  env          = terraform.workspace
  env_replicas = terraform.workspace == "prod" ? 3 : 1 # prod만 3개, 나머지는 1개
}

# modules/app 모듈을 호출해 환경별로 앱을 배포한다
module "spring_app" {
  source = "./modules/app"

  # 이름에 환경을 넣어 dev와 prod가 서로 충돌하지 않게 한다
  namespace    = "tf-app-${local.env}"
  app_name     = var.app_name
  image        = var.image
  replicas     = local.env_replicas
  app_version  = "v1-${local.env}"
  ingress_host = "${local.env}.tf.localhost"

  # 모듈은 terraform.tfvars를 직접 읽지 못하므로 루트에서 받아 넘겨준다
  db_password         = var.db_password
  seed_admin_password = var.seed_admin_password
  seed_user_password  = var.seed_user_password
}