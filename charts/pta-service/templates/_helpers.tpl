{{- define "pta-service.module" -}}
{{- required "module is required, e.g. pta-booking" .Values.module -}}
{{- end -}}

{{- define "pta-service.name" -}}
{{- .Release.Name | trunc 63 | trimSuffix "-" -}}
{{- end -}}

{{- define "pta-service.selector" -}}
app.kubernetes.io/name: {{ include "pta-service.module" . }}
app.kubernetes.io/instance: {{ .Release.Name }}
{{- end -}}

{{- define "pta-service.tag" -}}
{{- .Values.image.tag | default .Chart.AppVersion -}}
{{- end -}}

{{- define "pta-service.labels" -}}
{{ include "pta-service.selector" . }}
app.kubernetes.io/version: {{ include "pta-service.tag" . | quote }}
app.kubernetes.io/part-of: pta
app.kubernetes.io/managed-by: {{ .Release.Service }}
helm.sh/chart: {{ .Chart.Name }}-{{ .Chart.Version }}
{{- end -}}

{{- define "pta-service.image" -}}
{{- $repo := .Values.image.repository | default (printf "ghcr.io/vondacho/pt-agency/%s" (include "pta-service.module" .)) -}}
{{- printf "%s:%s" $repo (include "pta-service.tag" .) -}}
{{- end -}}
