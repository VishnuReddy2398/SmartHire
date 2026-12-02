{{- define "smarthire-platform.labels" -}}
app.kubernetes.io/part-of: smarthire-platform
app.kubernetes.io/managed-by: {{ .Release.Service }}
environment: {{ .Values.global.environment }}
{{- end -}}
