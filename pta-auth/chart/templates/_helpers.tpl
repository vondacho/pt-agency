{{- define "pta-auth.name" -}}
{{- .Release.Name | trunc 63 | trimSuffix "-" -}}
{{- end -}}

{{- define "pta-auth.selector" -}}
app.kubernetes.io/name: pta-auth
app.kubernetes.io/instance: {{ .Release.Name }}
{{- end -}}

{{- define "pta-auth.labels" -}}
{{ include "pta-auth.selector" . }}
app.kubernetes.io/version: {{ include "pta-auth.tag" . | quote }}
app.kubernetes.io/managed-by: {{ .Release.Service }}
helm.sh/chart: {{ .Chart.Name }}-{{ .Chart.Version }}
{{- end -}}

{{- define "pta-auth.tag" -}}
{{- .Values.image.tag | default .Chart.AppVersion -}}
{{- end -}}

{{/* the hostname without scheme, for the Ingress when ingress.host is not given */}}
{{- define "pta-auth.host" -}}
{{- .Values.ingress.host | default (regexReplaceAll "^https?://([^/:]+).*$" .Values.hostname "${1}") -}}
{{- end -}}

{{/* the path of the hostname's URL, without the trailing slash; empty when Keycloak is at the root */}}
{{- define "pta-auth.path" -}}
{{- regexReplaceAll "^https?://[^/]+" .Values.hostname "" | trimSuffix "/" -}}
{{- end -}}
