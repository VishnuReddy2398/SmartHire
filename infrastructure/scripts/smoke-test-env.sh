#!/usr/bin/env bash
# =============================================================================
# SmartHire Live Environment End-to-End API Smoke Test Suite
# Exercises all 7 backend microservices + Frontend over HTTPS via api-gateway:
#   frontend -> auth-service -> ai-service (enrich + chat) -> job-service ->
#   candidate-service (profile + PDF resume upload) -> pipeline-service ->
#   search-service -> notification-service
#
# Usage:
#   ./infrastructure/scripts/smoke-test-env.sh <BASE_URL> [RESUME_PDF_PATH]
# Example:
#   ./infrastructure/scripts/smoke-test-env.sh https://dev.52.151.205.169.sslip.io /Users/vishnureddy/Downloads/VishnuVardhanReddyResume.pdf
# =============================================================================
set -euo pipefail

BASE_URL="${1:-https://dev.52.151.205.169.sslip.io}"
BASE_URL="${BASE_URL%/}"
RESUME_PDF="${2:-/Users/vishnureddy/Downloads/VishnuVardhanReddyResume.pdf}"
TS="$(date +%s)"
REC_EMAIL="e2e.recruiter.${TS}@smarthire.test"
CAND_EMAIL="e2e.candidate.${TS}@smarthire.test"
PASS="SmartHireE2E#2026"

TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT

if [ ! -f "$RESUME_PDF" ]; then
  RESUME_PDF="${TMP_DIR}/sample-resume.pdf"
  printf '%%PDF-1.4\n1 0 obj<<>>endobj\ntrailer<<>>\n%%%%EOF\n' > "$RESUME_PDF"
fi

check_step() {
  local name="$1"
  local expected_regex="$2"
  local actual="$3"
  if [[ "$actual" =~ ^(${expected_regex})$ ]]; then
    echo "✅ PASS [$name] (HTTP $actual)"
  else
    echo "❌ FAIL [$name] (expected HTTP $expected_regex, got HTTP $actual)"
    exit 1
  fi
}

echo "=================================================================="
echo "SmartHire E2E API Smoke Suite -> $BASE_URL"
echo "Resume File: $RESUME_PDF"
echo "=================================================================="

# 1. Frontend UI availability
CODE=$(curl -sS -o /dev/null -w "%{http_code}" "${BASE_URL}/")
check_step "1. Frontend SPA (/)" "200" "$CODE"

# 2. Auth: Register Recruiter + /api/auth/me
CODE=$(curl -sS -o "${TMP_DIR}/rec_reg.json" -w "%{http_code}" \
  -X POST "${BASE_URL}/api/auth/register" \
  -H "Content-Type: application/json" \
  -d "{\"email\":\"${REC_EMAIL}\",\"password\":\"${PASS}\",\"firstName\":\"E2E\",\"lastName\":\"Recruiter\",\"role\":\"RECRUITER\"}")
check_step "2a. Register Recruiter (/api/auth/register)" "200|201" "$CODE"
REC_TOKEN=$(python3 -c "import json; print(json.load(open('${TMP_DIR}/rec_reg.json'))['accessToken'])")

CODE=$(curl -sS -o "${TMP_DIR}/me.json" -w "%{http_code}" \
  -H "Authorization: Bearer ${REC_TOKEN}" \
  "${BASE_URL}/api/auth/me")
check_step "2b. Auth Identity (/api/auth/me)" "200" "$CODE"

# 3. AI Service: Enrich Job Description (live Gemini)
CODE=$(curl -sS -o "${TMP_DIR}/enrich.json" -w "%{http_code}" \
  -X POST "${BASE_URL}/api/ai/enrich-jd?title=Principal+Java+Platform+Engineer" \
  -H "Authorization: Bearer ${REC_TOKEN}" \
  -H "Content-Type: text/plain" \
  -d "Build distributed microservices using Java 17, Spring Boot, Apache Kafka, PostgreSQL, Redis, Docker, and Kubernetes on Azure AKS.")
check_step "3. AI Enrich JD (/api/ai/enrich-jd)" "200" "$CODE"

# 4. Job Service: Create & Publish Job
CODE=$(curl -sS -o "${TMP_DIR}/job.json" -w "%{http_code}" \
  -X POST "${BASE_URL}/api/jobs" \
  -H "Authorization: Bearer ${REC_TOKEN}" \
  -H "Content-Type: application/json" \
  -d "{\"title\":\"Principal Cloud Architect ${TS}\",\"description\":\"Build distributed Java microservices with Spring Boot, Kafka, PostgreSQL, Redis, Docker, and Kubernetes on Azure AKS.\",\"requiredSkills\":[\"Java 17\",\"Spring Boot\",\"Kafka\",\"Kubernetes\",\"PostgreSQL\"],\"location\":\"Hyderabad / Remote\",\"jobType\":\"HYBRID\",\"salaryMin\":110000,\"salaryMax\":145000,\"experienceMinYears\":5,\"currency\":\"EUR\"}")
check_step "4a. Create Job (/api/jobs)" "200|201" "$CODE"
JOB_ID=$(python3 -c "import json; print(json.load(open('${TMP_DIR}/job.json'))['id'])")
COMPANY_ID=$(python3 -c "import json; print(json.load(open('${TMP_DIR}/job.json'))['companyId'])")

CODE=$(curl -sS -o "${TMP_DIR}/job_pub.json" -w "%{http_code}" \
  -X PUT "${BASE_URL}/api/jobs/${JOB_ID}/publish" \
  -H "Authorization: Bearer ${REC_TOKEN}")
check_step "4b. Publish Job (/api/jobs/${JOB_ID}/publish)" "200" "$CODE"

# 5. Auth: Register Candidate
CODE=$(curl -sS -o "${TMP_DIR}/cand_reg.json" -w "%{http_code}" \
  -X POST "${BASE_URL}/api/auth/register" \
  -H "Content-Type: application/json" \
  -d "{\"email\":\"${CAND_EMAIL}\",\"password\":\"${PASS}\",\"firstName\":\"Vishnu\",\"lastName\":\"Reddy\",\"role\":\"CANDIDATE\"}")
check_step "5. Register Candidate (/api/auth/register)" "200|201" "$CODE"
CAND_TOKEN=$(python3 -c "import json; print(json.load(open('${TMP_DIR}/cand_reg.json'))['accessToken'])")

# 6. Candidate Service: Save Profile + Upload PDF Resume to AKS PVC
CODE=$(curl -sS -o "${TMP_DIR}/profile.json" -w "%{http_code}" \
  -X POST "${BASE_URL}/api/candidates/profile" \
  -H "Authorization: Bearer ${CAND_TOKEN}" \
  -H "Content-Type: application/json" \
  -d "{\"firstName\":\"Vishnu\",\"lastName\":\"Reddy\",\"headline\":\"Senior Java & Cloud AI Engineer\",\"skills\":[\"Java 17\",\"Spring Boot\",\"Kafka\",\"Kubernetes\",\"Azure\"],\"experienceYears\":5,\"currentLocation\":\"India\",\"summary\":\"Experienced microservices and Azure cloud engineer.\"}")
check_step "6a. Save Candidate Profile (/api/candidates/profile)" "200|201" "$CODE"

CODE=$(curl -sS -o "${TMP_DIR}/upload.json" -w "%{http_code}" \
  -X POST "${BASE_URL}/api/candidates/resume/upload" \
  -H "Authorization: Bearer ${CAND_TOKEN}" \
  -F "file=@${RESUME_PDF}")
check_step "6b. Upload Resume PDF (/api/candidates/resume/upload)" "200" "$CODE"

# 7. Pipeline Service: Apply for Job
CODE=$(curl -sS -o "${TMP_DIR}/apply.json" -w "%{http_code}" \
  -X POST "${BASE_URL}/api/applications/apply" \
  -H "Authorization: Bearer ${CAND_TOKEN}" \
  -H "Content-Type: application/json" \
  -d "{\"jobId\":\"${JOB_ID}\",\"companyId\":\"${COMPANY_ID}\"}")
check_step "7. Candidate Apply (/api/applications/apply)" "200|201" "$CODE"
APP_ID=$(python3 -c "import json; print(json.load(open('${TMP_DIR}/apply.json'))['id'])")

# 8. Search Service: Elasticsearch Job Search (allow brief async Kafka index sync)
sleep 2
CODE=$(curl -sS -o "${TMP_DIR}/search.json" -w "%{http_code}" \
  "${BASE_URL}/api/search/jobs?q=Kafka")
check_step "8. Search Jobs Elasticsearch (/api/search/jobs)" "200" "$CODE"

# 9. Recruiter Pipeline: List Company Applications & Shortlist Candidate
CODE=$(curl -sS -o "${TMP_DIR}/apps.json" -w "%{http_code}" \
  -H "Authorization: Bearer ${REC_TOKEN}" \
  "${BASE_URL}/api/applications/company/mine")
check_step "9a. Recruiter Pipeline List (/api/applications/company/mine)" "200" "$CODE"

CODE=$(curl -sS -o "${TMP_DIR}/shortlist.json" -w "%{http_code}" \
  -X PUT "${BASE_URL}/api/applications/${APP_ID}/status" \
  -H "Authorization: Bearer ${REC_TOKEN}" \
  -H "Content-Type: application/json" \
  -d "{\"targetStatus\":\"SHORTLISTED\",\"reason\":\"Automated E2E shortlist verification\"}")
check_step "9b. Recruiter Shortlist Transition (/api/applications/${APP_ID}/status)" "200" "$CODE"

# 10. Notification Service: Fetch Candidate Notifications
CODE=$(curl -sS -o "${TMP_DIR}/notif.json" -w "%{http_code}" \
  -H "Authorization: Bearer ${CAND_TOKEN}" \
  "${BASE_URL}/api/notifications")
check_step "10. Notification Service (/api/notifications)" "200" "$CODE"

# 11. AI Service: Recruiter AI Chat (Gemini 2.5 Flash via Key Vault secret)
CONV_ID=$(python3 -c "import uuid; print(uuid.uuid4())")
CODE=$(curl -sS -o "${TMP_DIR}/chat.json" -w "%{http_code}" \
  -X POST "${BASE_URL}/api/ai/chat" \
  -H "Authorization: Bearer ${REC_TOKEN}" \
  -H "Content-Type: application/json" \
  -d "{\"conversationId\":\"${CONV_ID}\",\"query\":\"Summarize our backend Kafka and Kubernetes hiring status in 2 sentences.\"}")
check_step "11. AI Chat Gemini (/api/ai/chat)" "200" "$CODE"
python3 -c "import json; r=json.load(open('${TMP_DIR}/chat.json')); assert r.get('reply'), 'Empty AI reply'; print('   🤖 Gemini Reply Preview:', r['reply'][:140].replace('\n',' '))"

echo "=================================================================="
echo "ALL 11 LIVE E2E API CHECKS PASSED ON ${BASE_URL}"
echo "=================================================================="
