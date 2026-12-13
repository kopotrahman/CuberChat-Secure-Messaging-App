terraform {
  required_version = ">= 1.3.0"
  required_providers {
    google-beta = {
      source  = "hashicorp/google-beta"
      version = "~> 5.0"
    }
    local = {
      source  = "hashicorp/local"
      version = "~> 2.4"
    }
  }
}

variable "billing_account_id" {
  type        = string
  description = "The GCP Billing Account ID for the Blaze plan upgrade"
}

variable "project_id" {
  type        = string
  default     = "cuberchat-eea6a"
  description = "The Firebase / GCP Project ID"
}

variable "region" {
  type        = string
  default     = "nam5"
  description = "Firestore database location ID"
}

provider "google-beta" {
  project = var.project_id
}

# 1. Link Project with Billing Account (Required for Blaze Plan / Cloud Functions)
resource "google_project" "default" {
  provider        = google-beta
  project_id      = var.project_id
  name            = "CuberChat"
  billing_account = var.billing_account_id
  labels = {
    "firebase" = "enabled"
  }
}

# 2. Enable Required APIs
resource "google_project_service" "services" {
  for_each = toset([
    "firebase.googleapis.com",
    "firestore.googleapis.com",
    "identitytoolkit.googleapis.com",
    "cloudfunctions.googleapis.com",
    "cloudbuild.googleapis.com",
    "artifactregistry.googleapis.com",
    "run.googleapis.com"
  ])
  provider = google-beta
  project  = google_project.default.project_id
  service  = each.key
}

# 3. Initialize Firebase Services
resource "google_firebase_project" "default" {
  provider   = google-beta
  project    = google_project.default.project_id
  depends_on = [google_project_service.services]
}

# 4. Enable Authentication with Email/Password
resource "google_identity_platform_config" "auth" {
  provider = google-beta
  project  = google_project.default.project_id

  sign_in {
    allow_duplicate_emails = false
    email {
      enabled           = true
      password_required = true
    }
  }
  depends_on = [google_project_service.services]
}

# 5. Create Firestore Database in Native Production Mode
resource "google_firestore_database" "firestore" {
  provider    = google-beta
  project     = google_project.default.project_id
  name        = "(default)"
  location_id = var.region
  type        = "FIRESTORE_NATIVE"

  depends_on = [google_project_service.services]
}

# 6. Register the Android App
resource "google_firebase_android_app" "android" {
  provider     = google-beta
  project      = google_project.default.project_id
  display_name = "CuberChat Messenger"
  package_name = "com.cuberchat.messenger"

  depends_on = [google_firebase_project.default]
}

# 7. Auto-generate app/google-services.json
data "google_firebase_android_app_config" "android" {
  provider = google-beta
  project  = google_project.default.project_id
  app_id   = google_firebase_android_app.android.app_id
}

resource "local_file" "google_services_json" {
  content  = base64decode(data.google_firebase_android_app_config.android.config_file_contents)
  filename = "${path.module}/../app/google-services.json"
}
