# The deploy scripts' shared part (sourced, not run): the remote cluster, the published images, the Secrets.
#
# Environment:
#   KUBECONFIG     the remote cluster's kubeconfig (default ~/.kube/pta-remote.yaml, see pta-auth/README.md);
#                  ~/.kube/config is never used
#   PTA_NAMESPACE  the namespace (default pta)

namespace=${PTA_NAMESPACE:-pta}
export KUBECONFIG=${KUBECONFIG:-$HOME/.kube/pta-remote.yaml}

# Rancher Desktop puts helm and kubectl here
[[ -d "$HOME/.rd/bin" ]] && PATH="$HOME/.rd/bin:$PATH"

# Checks the tools and the cluster (the remote one only: a local one is refused), and makes the namespace.
k8s_init() {
  local tool server
  for tool in kubectl helm; do command -v "$tool" >/dev/null || { echo "$tool is needed" >&2; exit 1; }; done
  [[ -f "$KUBECONFIG" ]] || { echo "no kubeconfig $KUBECONFIG (see pta-auth/README.md, On Kubernetes)" >&2; exit 1; }
  server=$(kubectl config view --minify -o jsonpath='{.clusters[0].cluster.server}')
  if [[ "$server" =~ ://(localhost|127\.|\[::1\]|0\.0\.0\.0) ]]; then
    echo "the context $(kubectl config current-context) points to a local cluster ($server): not deployed" >&2
    exit 1
  fi
  echo "Cluster: $server (context $(kubectl config current-context)), namespace $namespace"
  kubectl version --request-timeout=15s >/dev/null || { echo "the cluster does not answer" >&2; exit 1; }
  kubectl get namespace "$namespace" >/dev/null 2>&1 || kubectl create namespace "$namespace"
}

# The image tag the last successful run of a CI workflow on main published (sha-<commit>).
ci_tag() {
  local workflow=$1 sha
  # a push to main publishes; gh's --status filter misses recent runs, hence the selection in jq
  sha=$(gh run list --workflow "$workflow" --branch main --limit 20 --json headSha,event,conclusion \
    --jq '[.[] | select(.event == "push" and .conclusion == "success")][0].headSha // empty' 2>/dev/null || true)
  [[ -n "$sha" ]] || { echo "no successful $workflow run on main found: give an image tag" >&2; exit 1; }
  echo "sha-${sha:0:7}"
}

# Checks that the Secret exists with every key of the example file: by name only, never the values.
check_secret() {
  local secret=$1 example=$2 keys missing
  keys=$(kubectl -n "$namespace" get secret "$secret" -o go-template='{{range $k, $v := .data}}{{$k}}{{"\n"}}{{end}}' 2>/dev/null) || {
    echo "the Secret $secret is missing in $namespace: kubectl -n $namespace create secret generic $secret --from-env-file=<file outside the repo>" >&2
    exit 1
  }
  missing=$(grep -o '^[A-Z_]*=' "$example" | tr -d = | while read -r key; do grep -qx "$key" <<<"$keys" || echo "$key"; done)
  [[ -z "$missing" ]] || { echo "the Secret $secret lacks: $(echo $missing)" >&2; exit 1; }
}
