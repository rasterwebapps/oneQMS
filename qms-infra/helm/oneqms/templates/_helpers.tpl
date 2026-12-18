{{- define "oneqms.fullname" -}}
{{- printf "%s" .Release.Name | trunc 63 | trimSuffix "-" -}}
{{- end -}}

{{- define "oneqms.coreApiName" -}}
{{- printf "%s-core-api" (include "oneqms.fullname" .) -}}
{{- end -}}

{{- define "oneqms.gatewayName" -}}
{{- printf "%s-realtime-gateway" (include "oneqms.fullname" .) -}}
{{- end -}}

{{- define "oneqms.webName" -}}
{{- printf "%s-web" (include "oneqms.fullname" .) -}}
{{- end -}}
