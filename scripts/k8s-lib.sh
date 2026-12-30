# The deploy scripts' shared part (sourced, not run): the remote cluster, the instance's values, the published images,
# the Secrets.
#
# Environment:
#   KUBECONFIG        the remote cluster's kubeconfig (default ~/.kube/pta-remote.yaml, see deploy/README.md);
#                     ~/.kube/config is never used
#   PTA_NAMESPACE     the namespace (default pta)
#   PTA_INSTANCE      the folder of deploy/ with the values (default jcloud)
#   PTA_INSTANCE_ENV  the file of the instance's own values (default .env/deploy/.<instance>.env in the repository,
#                     which git ignores)

namespace=${PTA_NAMESPACE:-pta}
export KUBECONFIG=${KUBECONFIG:-$HOME/.kube/pta-remote.yaml}

# Rancher Desktop puts helm and kubectl here
[[ -d "$HOME/.rd/bin" ]] && PATH="$HOME/.rd/bin:$PATH"

lib_root=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
instance_name=${PTA_INSTANCE:-jcloud}
instance="$lib_root/deploy/$instance_name"

# Loads the instance's own values (its hosts, its database...) from its env file: deploy/<instance>/*.yaml are a
# template whose placeholders, ${NAME}, they fill (see deploy/<instance>/<instance>.example.env). Each NAME_HOST also
# gives NAME_HOST_TLS, the name of its certificate's Secret (the host, dots as dashes, then -tls).
load_instance() {
  local env_file=${PTA_INSTANCE_ENV:-$lib_root/.env/deploy/.$instance_name.env} name
  [[ -d "$instance" ]] || { echo "no instance folder $instance" >&2; exit 1; }
  [[ -f "$env_file" ]] || {
    echo "no $env_file: copy deploy/$instance_name/$instance_name.example.env there and fill it in" >&2; exit 1; }
  set -a
  # shellcheck disable=SC1090
  source "$env_file"
  set +a
  while read -r name; do
    export "${name}_TLS=$(tr . - <<<"${!name}")-tls"
  done < <(compgen -e | grep '_HOST$' || true)
}

# A file of the instance with its placeholders filled, on stdout; a placeholder without a value stops it.
render() {
  # ${NAME} must have a value, ${NAME:-} may be empty
  perl -pe 's/\$\{([A-Za-z_][A-Za-z0-9_]*)(:-)?\}/defined $ENV{$1} && $ENV{$1} ne "" ? $ENV{$1} : defined $2 ? "" : die "$ARGV: no value for $1\n"/ge' "$1"
}

# Checks the tools and the cluster (the remote one only: a local one is refused), and makes the namespace.
k8s_init() {
  local tool server
  for tool in kubectl helm; do command -v "$tool" >/dev/null || { echo "$tool is needed" >&2; exit 1; }; done
  [[ -f "$KUBECONFIG" ]] || { echo "no kubeconfig $KUBECONFIG (see deploy/README.md, The kubeconfig)" >&2; exit 1; }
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

# Where ingress-nginx's calls come from, to add to a NetworkPolicy's list: its namespace or, when it runs on its node's own
# network, every address of that node (which one a pod sees depends on the cluster's network).
ingress_from() {
  local pods ns pod host address found=""
  pods=$(kubectl get pods -A -o go-template='{{range .items}}{{$p := .}}{{range .spec.containers}}{{$p.metadata.namespace}} {{$p.metadata.name}} {{if $p.spec.hostNetwork}}host{{else}}own{{end}} {{$p.status.phase}} {{.image}}{{"\n"}}{{end}}{{end}}') || {
    echo "this kubeconfig does not see the whole cluster, so not its ingress: use the cluster's own" >&2; exit 1; }
  while read -r ns pod host; do
    [[ -n "$ns" ]] || continue
    if [[ $host == own ]]; then
      found+=", { namespaceSelector: { matchLabels: { kubernetes.io/metadata.name: $ns } } }"
      continue
    fi
    for address in $(kubectl -n "$ns" exec "$pod" </dev/null -- cat /proc/net/fib_trie \
        | awk '/\|--/ {a = $2} /host LOCAL/ && a !~ /^127\./ {print a}' | sort -u); do
      found+=", { ipBlock: { cidr: $address/32 } }"
    done
  done < <(awk '$4 == "Running" && $5 ~ /ingress-nginx\/controller|nginx-ingress/ {print $1, $2, $3}' <<<"$pods" | sort -u)
  [[ -n "$found" ]] || { echo "ingress-nginx is not found: Stripe's notifications would be stopped; nothing changed" >&2; exit 1; }
  echo "$found"
}
