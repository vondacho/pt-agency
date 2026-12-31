# Playbook: deploying to and operating the cluster

The commands, by task. The why and the first-time preparation are in [README.md](README.md) and
[pta-zitadel](../pta-auth/zitadel/README.md) (the sign-in).

Marks: 🔎 only reads · ✏️ changes the cluster · ⚠️ interrupts users or can lose data.

## 0. Every session, first

```sh
cd ~/Labor/github/pt-agency
export PATH="$HOME/.rd/bin:$PATH"               # kubectl and helm, from Rancher Desktop
export KUBECONFIG=~/.kube/pta-remote.yaml       # the remote cluster; without it kubectl talks to Rancher's local one
set -a; source .env/deploy/.jcloud.env; set +a  # JCLOUD_HOST, PTA_AUTH_HOST, PTA_POSTGRESQL_HOST... used below

kubectl config current-context                  # must say pta-remote
```

The context's namespace is already `pta`, so neither `kubectl` nor `helm` needs `-n pta`.
In zsh, quote anything with `?`, `*` or `[ ]`.

A new access token (kubectl answers `Unauthorized`), typed without showing it:

```sh
read -s T && kubectl config set-credentials pta-remote --token="$T"; unset T
```

## 1. Is everything all right? 🔎

```sh
kubectl get pods                                # READY 1/1 everywhere, RESTARTS not growing
kubectl get nodes; kubectl top nodes; kubectl top pods --sort-by=memory
kubectl get events --sort-by=.lastTimestamp | tail -20
helm list                                       # STATUS deployed everywhere

# only the pods that are not ready
kubectl get pods -o json | jq -r '.items[] | select(any(.status.containerStatuses[]?; .ready|not)) | .metadata.name'

# from outside: 200 or 302 is fine
for h in $PTA_AUTH_HOST $PTA_WWW_HOST $PTA_OFFICE_HOST $PTA_COACH_HOST $PTA_CONSOLE_HOST; do
  curl -s -o /dev/null -m 10 -w "$h %{http_code}\n" "https://$h/"; done
```

Which versions run:

```sh
kubectl get deploy -o 'custom-columns=NAME:.metadata.name,IMAGE:.spec.template.spec.containers[0].image'
```

Dashboards: `https://$JCLOUD_HOST/grafana` (metrics, "Traces by service"), `/jaeger`, `/prometheus`,
`/kubernetes-dashboard`. Grafana's administrator password, to the clipboard:

```sh
kubectl -n kubernetes-monitoring get secret monitoring-grafana -o 'jsonpath={.data.admin-password}' | base64 -d | pbcopy
```

## 2. Deploy ✏️

Push to `main`, let CI publish the image, then deploy: from GitHub (Actions → cd-deploy → Run workflow, also from the
phone; by itself after each merge when `PTA_DEPLOY_MODE` is `continuous`: [README.md](README.md#deploying-from-github)),
or from this machine:

```sh
git push origin main
gh run list --branch main --limit 10            # wait for "completed success" of ci-<module>
gh run watch                                    # follow one

scripts/deploy-services.sh pta-booking          # one module, the last successful image of main
scripts/deploy-services.sh pta-tenant pta-booking
PTA_IMAGE_TAG=sha-1234567 scripts/deploy-services.sh pta-booking   # a precise image
PTA_IMAGE_VARIANT=jvm scripts/deploy-services.sh pta-booking       # the JVM image instead of the native one
```

Modules: `nats pta-tenant pta-shopping pta-training pta-customer pta-booking pta-invoicing pta-customers-portal
pta-backoffice-portal pta-coaches-portal pta-admin-portal pta-backup pta-watch`. The script checks the Secret's keys and waits until the
pods are ready; a service migrates its schema at its start.

Zitadel and its sign-in pages: section 12.

## 3. Go back to the previous version ✏️

```sh
helm history pta-booking
helm rollback pta-booking --wait                # the previous revision
helm rollback pta-booking 4 --wait              # that one
```

**A portal: never back to a revision from before 18 December 2026**: it signs in through Keycloak, which is gone.

Helm brings back the image and the settings, **not the database**: a schema migration stays. If the older version
cannot live with it, deploy a fix instead. An interrupted deployment ("another operation is in progress"): `helm
history`, then roll back to the last revision `deployed` or `superseded`.

## 4. Restart, stop, start

```sh
kubectl rollout restart deploy/pta-invoicing    # ✏️ the new pod is ready before the old one stops
kubectl rollout status deploy/pta-invoicing
kubectl scale deploy/pta-invoicing --replicas=0 # ⚠️ stop it; --replicas=1 starts it again
```

The next `helm upgrade` may set the replicas back to the chart's 1.

## 5. Find out what is wrong 🔎

```sh
kubectl describe pod -l app.kubernetes.io/instance=pta-booking | tail -30   # probes, events, why it does not start
kubectl logs deploy/pta-booking --tail=200
kubectl logs deploy/pta-booking -f                                          # follow
kubectl logs deploy/pta-booking --since=1h | grep -E 'ERROR|WARN'
kubectl logs -l app.kubernetes.io/instance=pta-booking --previous           # before its last crash
kubectl -n ingress-nginx logs ds/nginx-ingress-controller --since=10m       # what reaches the cluster
```

A service's health, check by check (in two terminals, or with `&`):

```sh
kubectl port-forward deploy/pta-invoicing 19000:9000
curl -s localhost:19000/q/health | jq '.checks[] | {name, status, data}'
```

| What you see | Usually | Do |
|---|---|---|
| `0/1 Running` | a readiness check fails | its health, above |
| `CrashLoopBackOff` | a setting or Secret key missing, or the database | `logs … --previous` |
| `ImagePullBackOff` | no such tag, or a private ghcr.io package | `describe pod`; the package's visibility on GitHub |
| `OOMKilled` (`describe pod`) | the memory limit | raise it in `deploy/jcloud/`, deploy |
| `Pending` | no room on the nodes | `kubectl describe nodes \| grep -A8 'Allocated'` |
| 503 in the browser | no ready pod behind the Ingress | `kubectl get pods` |
| 404 on move, office or coach | no business registered for that host | the console |

## 6. Events (NATS)

The streams and their consumers; `waiting` should go back to 0: 🔎

```sh
kubectl get --raw '/api/v1/namespaces/pta/pods/pta-nats-0:8222/proxy/jsz?consumers=true' \
  | jq -c '.account_details[]?.stream_detail[]? | {name, msgs:.state.messages,
      consumers:[.consumer_detail[]? | {name, waiting:.num_pending, unacked:.num_ack_pending}]}'
```

`unacked` that stays above 0: a message cannot be applied for now. The service says which in its logs ("not applied", "not
refunded") and tries again, each hour at the least.

`PTA_DEAD` names the messages given up on before pta-customer 0.25.0 and pta-invoicing 0.20.0: nothing is added to it any
more. To see and replay them, on your machine with `nats` (`brew install nats-io/nats-tools/nats`) and `jq`:

```sh
kubectl port-forward pta-nats-0 4222 &
n() { nats -s nats://localhost:4222 --user pta \
  --password "$(kubectl get secret pta-customer -o json | jq -r '.data.PTA_NATS_PASSWORD | @base64d')" "$@"; }

for i in $(seq 1 "$(n stream info PTA_DEAD --json | jq .state.last_seq)"); do                    # 🔎 what was given up on
  s=$(n stream get PTA_DEAD "$i" --json 2>/dev/null | jq -r '.data | @base64d | fromjson | .stream_seq')
  [ -n "$s" ] && n stream get PTA_BOOKING "$s" --json | jq -r '"\(.seq) \(.subject) \(.data | @base64d)"'
done

m=$(n stream get PTA_BOOKING 1234 --json)       # ✏️ replay one, by its number: applied once, even if it was already
jq -r '.data | @base64d' <<< "$m" | n pub "$(jq -r .subject <<< "$m")" --force-stdin
kill %1
```

A message is kept 14 days: past that, `stream get PTA_BOOKING` finds nothing, and the credit is given back by hand.

The table `booking.outbox` holds what pta-booking has yet to
send: it empties by itself, within a minute once NATS answers.

**A service stays `0/1` with "Publish processor unhealthy for channel: booking-events"**: NATS answered too slowly
once, and the service stopped listening. It does not recover by itself. ✏️

```sh
kubectl logs pta-nats-0 -c nats --tail=20       # "took too long": the storage was slow
kubectl rollout restart deploy/pta-invoicing
```

## 7. Secrets ✏️

The files in `.env/secrets` are the only source: edit the file, then replace the Secret and restart.

```sh
kubectl get secret pta-booking -o json | jq -r '.data | keys[]'     # 🔎 the keys, never the values

m=pta-invoicing                                 # a portal's Secret: pta-<portal>-zitadel
kubectl create secret generic $m --from-env-file=.env/secrets/$m.env                                       # new
kubectl create secret generic $m --from-env-file=.env/secrets/$m.env --dry-run=client -o yaml \
  | kubectl replace -f -                                                                                    # changed
kubectl rollout restart deploy/$m               # a portal: deploy/pta-<portal>, without -zitadel
```

- A database password changes in PostgreSQL too (`alter user … with password …`), NATS's in every Secret that has it.
- **Invitations** (from pta-customer 0.19.0) need two keys more in `pta-customer`, added **before** it is deployed; the
  password is the mailbox's Zitadel sends from (change it in both):

  ```sh
  read -rsp 'Mailbox password: ' p; printf 'PTA_SMTP_PASSWORD=%s\nPTA_INVITATION_HASH_KEY=%s\n' "$p" "$(openssl rand -hex 32)" >> .env/secrets/pta-customer.env; unset p
  ```

  Then replace the Secret as above. Keep `PTA_INVITATION_HASH_KEY`: with another one, clients may invite again who was
  invited already.
- **The Team page** (from pta-backoffice-portal 0.19.0) needs two keys more in `pta-backoffice-portal-zitadel`, added
  **before** it is deployed. First deploy pta-booking, pta-customer and the three other portals (the setup shortens the
  access tokens, which the portals of before renew badly when a page asks for several things at once). Then run
  Zitadel's setup again (section 12), which makes the machine user `pta-team`, and:

  ```sh
  grep -E '^(PTA_TEAM_CLIENT_SECRET|PTA_ZITADEL_PROJECT_ID)=' .env/secrets/zitadel-operhythm.env >> .env/secrets/pta-backoffice-portal-zitadel.env
  m=pta-backoffice-portal-zitadel
  kubectl create secret generic $m --from-env-file=.env/secrets/$m.env --dry-run=client -o yaml | kubectl replace -f -
  kubectl get secret $m -o json | jq -r '.data | keys[]'            # 🔎 five keys
  ```

  Deploy the back office at once after it. Access tokens last 15 minutes from then on, no longer 12 hours: who is taken off a team loses its portals within
  that time.
- **Never change** `masterkey` of `pta-zitadel`: Zitadel could no longer read its own secrets.
- Keep a copy of `.env/secrets` in your password manager: git does not have it.

## 8. Database

PostgreSQL is on the private network only: go through a pod. It asks for the password.

```sh
kubectl run pgtools --image=postgres:18 --restart=Never --command -- sleep 7200     # ✏️ lives two hours
kubectl wait --for=condition=Ready pod/pgtools

kubectl exec -it pgtools -- psql -h $PTA_POSTGRESQL_HOST -U <admin> -d pta
kubectl exec -it pgtools -- psql -h $PTA_POSTGRESQL_HOST -U <admin> -d pta -c '\dn'   # the services' schemas
```

### Backups

The job `pta-backup` ([why so](../docs/architecture/0016-backups.md)) runs at 00:17, 06:17, 12:17 and 18:17 UTC. It reads `pta`
and `zitadel`, restores each into an empty PostgreSQL of its own to prove it, encrypts it, and locks it in the S3 store: the
first of each day for 30 days, the others for 7. 🔎

```sh
kubectl get cronjob pta-backup -o 'custom-columns=LAST:.status.lastSuccessfulTime,SCHEDULE:.spec.schedule'   # under 6 hours ago
kubectl get jobs -l app.kubernetes.io/name=pta-backup
kubectl logs -l app.kubernetes.io/name=pta-backup --tail=20       # "restored, … rows", "kept as …"; or "FAILED", and why
scripts/restore-backup.sh list                                    # what is in the store
```

One more, now ✏️ (before an upgrade, or a risky change):

```sh
j=backup-$(date +%H%M%S); kubectl create job --from=cronjob/pta-backup $j && kubectl wait --for=condition=complete --timeout=30m job/$j
kubectl logs job/$j
```

**The key.** The cluster only has its public half: it writes backups it cannot read. The private half
(`AGE-SECRET-KEY-…`) is in the password manager **and** on paper or a USB stick, elsewhere. Lost, no backup can be read again,
by anybody. A new key (`age-keygen`) serves the backups made from then on: keep the former one 30 days more.
`.env/secrets` is kept beside it: without its `masterkey`, Zitadel's backup is of no use.

**Once, the first time** ✏️:

1. A bucket **with Object Lock**, which can only be chosen when it is made, and an access to it.
2. The key, on this machine (`brew install age`). Copy the line `AGE-SECRET-KEY-…` to both places, then delete the file:
   ```sh
   umask 077; age-keygen -o ~/pta-backup-key.txt        # shows the public key, age1…
   ```
3. `scripts/new-service-secrets.sh` makes `.env/secrets/pta-backup.env` and `pta-backup.sql` (it keeps the files there
   already). Fill in the first: the store, its access, the public key.
4. `scripts/check-backup-store.sh`: six `ok`. With one `WRONG`, stop there: this store does not protect the backups.
5. The user `backup`, which reads everything and changes nothing, then the Secret:
   ```sh
   kubectl cp .env/secrets/pta-backup.sql pgtools:/tmp/backup.sql
   kubectl exec -it pgtools -- psql -h $PTA_POSTGRESQL_HOST -U <admin> -d pta -v ON_ERROR_STOP=1 -f /tmp/backup.sql
   kubectl exec pgtools -- rm /tmp/backup.sql
   kubectl create secret generic pta-backup --from-env-file=.env/secrets/pta-backup.env
   ```
6. After `scripts/deploy-services.sh pta-backup`, one now (above), and its restore (below).
   `ImagePullBackOff`: the image is new, and may still be private; GitHub → Packages → `pt-agency/pta-backup` → Package
   settings → Change visibility → Public (it holds the program, nothing secret).

### Restoring

First beside the live database, which nothing here touches ✏️. The pod `pgtools` must be there (top of this section):

```sh
export PTA_POSTGRESQL_ADMIN=<admin>
f=$(scripts/restore-backup.sh fetch pta)                          # the last one, or a name of the list; asks for the key
scripts/restore-backup.sh load "$f" pta_restored                  # asks twice for the administrator's password
kubectl exec -it pgtools -- psql -h $PTA_POSTGRESQL_HOST -U $PTA_POSTGRESQL_ADMIN -d pta_restored \
  -c 'select count(*) as sessions, max(updated_at) as last_change from booking.session'
rm "$f"                                                           # it holds everything about everyone
```

**Every three months**, this much, for both databases, then `drop database pta_restored`: a backup never restored is a hope.

In place of the live one ⚠️, when it is lost or wrong. What happened since the backup is gone:

```sh
for m in pta-booking pta-customer pta-invoicing pta-shopping pta-tenant pta-training; do kubectl scale deploy/$m --replicas=0; done
kubectl exec -it pgtools -- psql -h $PTA_POSTGRESQL_HOST -U $PTA_POSTGRESQL_ADMIN -d postgres \
  -c 'alter database pta rename to pta_before' -c 'alter database pta_restored rename to pta'      # nothing is thrown away yet
for m in pta-booking pta-customer pta-invoicing pta-shopping pta-tenant pta-training; do kubectl scale deploy/$m --replicas=1; done
```

For `zitadel`, the same with `deploy/pta-zitadel` and `deploy/pta-zitadel-login`. On a new server, first create the roles:
`.env/secrets/pta-schemas.sql` without its `create schema` lines, and Zitadel's role; then load as `pta` and `zitadel`.

Then look for what the platform no longer knows: the payments Stripe took since the backup (Dashboard → Payments, from
its time on; a payment without its order in the back office's Payments is given back in Stripe), and tell the clients
who booked since. Once all is well, `drop database pta_before`.

```sh
kubectl delete pod pgtools                      # when done
```

After a PostgreSQL failover, the services still point to the old primary: set the new address as
`PTA_POSTGRESQL_HOST` in `.env/deploy/.jcloud.env` and deploy the six services again. Zitadel follows by itself.

## 9. Certificates and addresses

cert-manager renews by itself, about 30 days before the end.

```sh
kubectl get certificate -o 'custom-columns=NAME:.metadata.name,READY:.status.conditions[0].status,EXPIRES:.status.notAfter'
dig +short $PTA_WWW_HOST                        # the ingress node's public IP
kubectl describe certificate,certificaterequest,order,challenge | grep -iE 'reason|message' | sort -u   # not READY: why
kubectl get ingress
```

## 10. Nodes ⚠️

```sh
kubectl describe node <node> | sed -n '/Conditions/,/Addresses/p;/Allocated/,$p'    # 🔎
kubectl cordon <node>                                        # no new pods there
kubectl drain <node> --ignore-daemonsets --delete-emptydir-data   # move its pods away; check the other has room
kubectl uncordon <node>                                      # back in service
```

The node with the public IP carries all the traffic: while it restarts, every site **and kubectl** are unreachable.
Every module has one replica, so a drain interrupts each one briefly.

## 11. Businesses

Registered in the console (`https://$PTA_CONSOLE_HOST`). Brand texts, from an instance folder ✏️:

```sh
kubectl port-forward svc/pta-tenant 18086:8080 &
export PTA_CALLER_KEY=$(sed -n 's/^PTA_CALLER_KEY=//p' .env/secrets/pta-admin-portal-zitadel.env)   # as the console
scripts/push-brand.py <instance folder> http://localhost:18086 --keep-languages --dry-run   # then without --dry-run
kill %1; unset PTA_CALLER_KEY
```

**A business's own address** for one of its portals (e.g. `lucia-nunez.move.operhythm.online`, or a domain of
its own such as `zumba.lc-impact.ch`) ✏️:

1. DNS: an A record to the ingress node's public IP (`dig +short $PTA_WWW_HOST`), or a CNAME to the portal's main
   host. Let's Encrypt checks it before issuing the certificate, so this comes first:
   ```sh
   dig +short <host>                               # must give the ingress node's IP
   ```
2. Add the host to `.env/deploy/.jcloud.env`, comma separated: `PTA_WWW_EXTRA_HOSTS` (customer site),
   `PTA_OFFICE_EXTRA_HOSTS` (back office), `PTA_COACH_EXTRA_HOSTS` (coaches' workspace). Then deploy that portal and
   wait for its certificate (Secret `<host with dashes>-tls`, usually under a minute):
   ```sh
   scripts/deploy-services.sh pta-customers-portal       # or pta-backoffice-portal, pta-coaches-portal
   kubectl get certificate | grep <host with dashes>     # READY True
   curl -sI https://<host>/ | head -1                    # 404 until step 3
   ```
   The deployments from GitHub have their own copy of that file, the secret `PTA_JCLOUD_ENV`: give it the new one, or
   the next of them takes the host away again:
   ```sh
   gh secret set PTA_JCLOUD_ENV --env jcloud < .env/deploy/.jcloud.env
   ```
3. In the console, the business: add the host for its portal (keep the others), save, then **bring up to date**:
   sign-in then accepts the address (the portal's app at Zitadel comes back to it).

Removing one: the other way round (console, then the variable and a deploy). A host belongs to one business only.

## 12. Zitadel: install, set up, upgrade

Needs the DNS record, the database and the Secret `pta-zitadel` (see its [README](../pta-auth/zitadel/README.md)).

```sh
helm repo add zitadel https://charts.zitadel.com              # once
helm dependency build pta-auth/zitadel/chart
helm upgrade --install pta-zitadel pta-auth/zitadel/chart \
  -f pta-auth/zitadel/chart/values-operhythm.yaml --wait --timeout 10m                      # ✏️

kubectl get pods -l app.kubernetes.io/instance=pta-zitadel
kubectl logs job/pta-zitadel-setup -c zitadel-setup -f        # in another terminal, while it installs
curl -s https://auth.operhythm.online/.well-known/openid-configuration | jq .issuer
```

The sign-in pages' image is the one named in `pta-auth/zitadel/chart/values.yaml` (`zitadel.login.image.tag`): change it
there after a change of `pta-auth/login`, not with `--set`, which the next upgrade forgets.

Its setup (again after a change of `operhythm.json`) ✏️:

```sh
umask 077
kubectl get secret pta-setup-sa-pat -o 'jsonpath={.data.pat}' | base64 -d > .env/secrets/setup.pat
read -s PTA_SMTP_PASSWORD && export PTA_SMTP_PASSWORD
ZITADEL_URL=https://auth.operhythm.online ZITADEL_TOKEN_FILE=.env/secrets/setup.pat \
  npx tsx pta-auth/zitadel/setup/setup.ts pta-auth/zitadel/setup/operhythm.json .env/secrets/zitadel-operhythm.env
rm .env/secrets/setup.pat; unset PTA_SMTP_PASSWORD
```

Always write to the **same** `zitadel-operhythm.env`: without it the setup makes new client secrets, and the portals'
stop working.

The portals' client ids and secrets are in their Secrets `pta-<portal>-zitadel` (section 7).

Before an upgrade, what would change (the checksums of `login-service-key` always differ; its private key is left out) 🔎:

```sh
diff <(helm get manifest pta-zitadel) \
  <(helm template pta-zitadel pta-auth/zitadel/chart -n pta -f pta-auth/zitadel/chart/values-operhythm.yaml --no-hooks) \
  | grep -vE 'tls\.(crt|key)'
```

## 13. Demo businesses

Seven made-up businesses, `demo-*` ([demo/README.md](../demo/README.md)), with no online payment. Their accounts'
passwords are in `demo/.passwords.env` (not in git).

First time ✏️:
1. DNS: for each business, `<slug>.operhythm.online`, `<slug>.office.operhythm.online` and
   `<slug>.coach.operhythm.online` to the ingress node (section 11, step 1).
2. Add them to `.env/deploy/.jcloud.env`: `demo/demo.sh add all --dry-run` prints the three lists at its end, for
   `PTA_WWW_EXTRA_HOSTS`, `PTA_OFFICE_EXTRA_HOSTS` and `PTA_COACH_EXTRA_HOSTS`. Then give
   GitHub its copy, deploy the three portals and wait for the certificates (section 11, step 2).
3. Add them:
   ```sh
   demo/demo.sh add demo-gym          # one first: check its three portals and a sign-in
   demo/demo.sh add all
   ```

One more later, its folder merged into `demo/businesses` ✏️, e.g. `demo-winter-scooter`:
1. Its three hosts, printed at the end of `demo/demo.sh add demo-winter-scooter --dry-run`: a DNS record for each.
2. Each **added** to the end of its list in `.env/deploy/.jcloud.env`, after a comma: the dry run prints the new
   business's alone, and what a list no longer has loses its address. Then GitHub's copy, and the three portals:
   ```sh
   for h in demo-winter-scooter{,.office,.coach}.operhythm.online; do dig +short $h; done   # 🔎 the ingress node's IP, three times
   gh secret set PTA_JCLOUD_ENV --env jcloud < .env/deploy/.jcloud.env
   scripts/deploy-services.sh pta-customers-portal pta-backoffice-portal pta-coaches-portal
   kubectl get certificate | grep demo-winter-scooter                                       # 🔎 READY True, three times
   ```
3. The business: `demo/demo.sh add demo-winter-scooter`. The others are left as they are.

Then ✏️:

```sh
demo/demo.sh list                    # 🔎
demo/demo.sh reset <slug ...|all>    # back to their files, the planning from today: after a demo, or every few weeks
demo/demo.sh remove <slug ...|all>   # ⚠️ content, accounts and the business are gone
```

## 14. An alert came

`pta-watch` looks at the platform every minute, from inside the cluster; GitHub looks at the sites from the outside, about
every 15 minutes (Actions → watch). Told once when something lasts, each day it still does, and when it is over.
[Why so](../docs/architecture/0017-alerts.md).

| The alert | What it means | What to do |
|---|---|---|
| **… is not ready** (5 minutes) | None of its pods answers: that part of the platform is down | Section 5; if it came with a deployment, section 3. All at once: the node (section 10) or the database |
| **… keeps restarting** (3 in an hour) | It starts, then stops: often its memory, a setting or the database | `kubectl logs deploy/<module> --previous`, `kubectl describe pod` ("OOMKilled": memory) |
| **no backup has succeeded for 7 hours** | The last good one is getting old; those made stay | `kubectl logs -l app.kubernetes.io/name=pta-backup --tail=20` says why; then one now (section 8) |
| **the backups' job is gone** (5 minutes) | It was uninstalled: no more backups are made | `scripts/deploy-services.sh pta-backup` |
| **events wait for …, or cannot be applied** (30 minutes) | A credit, a pass or a refund is late, not lost | Section 6: the logs of that service say which, and why |
| **pta-booking cannot send its events** (10 minutes) | NATS does not take them; they are kept in the database | Section 6: `kubectl logs pta-nats-0 -c nats --tail=20`. They leave by themselves after |
| **a payment to be given back is not** (1 day) | Stripe refuses a refund, each hour | Back office → Payments, then Stripe's Dashboard: often the business's balance is too low |
| **the mailbox refuses the platform's sign-in** (30 minutes) | **No e-mail leaves, sign-in codes included** | Sign in to the mailbox yourself. Its password changed: in the Secrets `pta-customer`, `pta-watch` and Zitadel (section 7) |
| **… does not answer the watcher** (5 minutes) | It cannot look there: what depends on it is not watched | Section 1. Everything else works: `kubectl logs deploy/pta-watch` |
| **<site> does not answer** (from the outside) | Nobody can reach it, whatever the cluster thinks | All of them: the nodes (section 10), the Jelastic dashboard, the DNS. One: sections 5 and 9 |
| **…/pta-watch/alive does not answer as it should** | The watcher no longer looks, or can tell nobody | `kubectl logs deploy/pta-watch --tail=20`, then restart it |
| **the certificate of … ends on …** | It was not renewed: the browsers will refuse the site that day | Section 9 |

The two about the backups only come with `PTA_WATCH_BACKUPS: "true"` in `deploy/jcloud/pta-watch.yaml`: to be set once
`pta-backup` is in service.

**It is planned** (a service stopped on purpose, an upgrade): silence the topic for an hour in the ntfy app. The alerts still come by e-mail.

It does not watch the database servers' disk and memory, which are outside the cluster: set that in Jelastic's dashboard (the
PostgreSQL node → Load Alerts: disk and memory over 80 %).

**Once, the first time** ✏️:

1. `scripts/new-service-secrets.sh` makes `.env/secrets/pta-watch.env` and `pta-watch.sql` (it keeps the files there already).
   Fill in the mailbox's password and your e-mail address.
2. The app ntfy on the phone: subscribe to the name `PTA_NTFY_TOPIC` has in that file. Let it through "do not disturb" if you want
   to be woken. Whoever knows that name reads the alerts and can send false ones: it is a password.
3. The user `watch`, which reads two tables and changes nothing, then the Secret:
   ```sh
   kubectl cp .env/secrets/pta-watch.sql pgtools:/tmp/watch.sql
   kubectl exec -it pgtools -- psql -h $PTA_POSTGRESQL_HOST -U <admin> -d pta -v ON_ERROR_STOP=1 -f /tmp/watch.sql
   kubectl exec pgtools -- rm /tmp/watch.sql
   kubectl create secret generic pta-watch --from-env-file=.env/secrets/pta-watch.env
   ```
4. GitHub, for the check from the outside:
   ```sh
   sed -n 's/^PTA_NTFY_TOPIC=//p' .env/secrets/pta-watch.env | tr -d '\n' | gh secret set PTA_NTFY_TOPIC
   gh variable set PTA_WATCH_ADDRESSES --body "https://$PTA_AUTH_HOST/.well-known/openid-configuration https://<site of a business>/ https://<its back office>/ https://<its coaches' portal>/ https://$PTA_CONSOLE_HOST/ https://$JCLOUD_HOST/pta-watch/alive"
   ```
   The three in the middle are those of one of the businesses, as in the console. `$PTA_WWW_HOST` and the like belong to none
   and answer 404: the check would always fail.
5. After `scripts/deploy-services.sh pta-watch`: `kubectl exec deploy/pta-watch -- node dist/watch.mjs test`, and Actions → watch →
   Run workflow.

GitHub e-mails its own failed runs too, every 15 minutes while it lasts: Settings → Notifications → Actions turns that off. It
stops scheduled workflows after 60 days without a commit, and writes before: "Enable workflow" on its page.

## 15. Who may call whom

A service answers only the callers it knows ([ADR 0018](../docs/architecture/0018-known-callers.md)); each caller's key is
in its Secret, the services' main key in theirs. Who is allowed: `pta.callers.…` in each service's
`application.properties`.

| Caller | Asks |
|---|---|
| customers' portal, back office, coaches' portal | every service; only the back office changes its business, never reads the health answers |
| console | pta-tenant (registers the businesses), the fees of pta-invoicing |
| sign-in pages (`pta-login`) | pta-tenant, the brands |
| pta-booking | pta-customer, pta-shopping |
| pta-customer | pta-shopping, pta-tenant; when an account is closed, and two years later, pta-booking and pta-training, for that only |
| pta-invoicing | the five others |
| Stripe | `/webhooks/stripe` of pta-invoicing, without a key: with its own signature |

**The first time** ✏️. The keys before the images, as the deployment checks that they are there:

```sh
scripts/new-service-secrets.sh                  # adds the keys the files lack; shows none
kubectl create secret generic pta-login --from-env-file=.env/secrets/pta-login.env
for m in pta-{tenant,shopping,training,customer,booking,invoicing} pta-{customers,backoffice,coaches,admin}-portal-zitadel; do
  # this key only: the others stay as they are in the cluster
  kubectl patch secret $m -p "$(sed -nE 's/^(PTA_CALLERS?_KEY)=(.*)$/{"stringData":{"\1":"\2"}}/p' .env/secrets/$m.env)"
done

scripts/deploy-services.sh pta-tenant pta-shopping pta-training pta-customer pta-booking pta-invoicing
scripts/deploy-services.sh pta-customers-portal pta-backoffice-portal pta-coaches-portal pta-admin-portal
```

Then the sign-in pages, with the image that knows its key (section 12). With `PTA_CALLERS: tell` in
`jcloud/services.yaml`, the services answer everybody meanwhile, and say who should not be 🔎:

```sh
for m in tenant shopping training customer booking invoicing; do
  kubectl logs deploy/pta-$m --since=24h | grep 'PTA_CALLERS=tell' | sed "s/^/$m: /"; done | tail -20
```

Nothing for a day, signing in and paying included: `PTA_CALLERS: refuse`, and deploy the six again. **Somebody is refused
who should not be**: back to answering, at once, until the cause is found ✏️:

```sh
for m in tenant shopping training customer booking invoicing; do kubectl set env deploy/pta-$m PTA_CALLERS=tell; done
```

**Another main key** (a service's Secret was seen): `rm .env/secrets/pta-callers.env`, remove the lines
`PTA_CALLERS_KEY=` and `PTA_CALLER_KEY=` of the other files; then `tell`, the steps above (`kubectl delete secret pta-login`
first), `refuse`. One portal's key
cannot be changed alone: it is worked out from the main one.

## 16. The network, and what is open to the outside

Which pod may reach which: [`jcloud/network.yaml`](jcloud/network.yaml), one file to read. Everybody else is stopped before
the service hears anything. The portals and Zitadel are public and have no rule.

**Applying it** ✏️, from this machine: it finds where Stripe's notifications come from, ingress-nginx, which GitHub's
deployer may not see:

```sh
scripts/check-network.sh                        # before: "stranger -> …: open, not closed" everywhere, the rest ok
scripts/deploy-services.sh network
scripts/check-network.sh                        # after: "Everything is as it should be."
```

Then in Stripe's Dashboard, the webhook endpoint: resend a notification, which must be delivered (200).

- **The stranger still finds everything open**: this cluster accepts such rules without enforcing them. That depends on its
  network plugin (`kubectl -n kube-system get pods`: Calico, Cilium and Weave enforce them, Flannel alone does not). They do
  no harm there, and the callers' keys still protect the services (section 15).
- **Stripe's line is WRONG, or a notification fails**: `kubectl delete networkpolicy pta-invoicing`, at once; the others
  stay. After ingress-nginx moves to another node, apply `network` again: its addresses change.
- **Anything else is stopped that should not be**: `kubectl delete networkpolicy -l app.kubernetes.io/part-of=pta` takes all
  the rules away, at once; nothing restarts.
- `kubectl port-forward` still works, as it comes from the node.

A new caller of a service goes in two places: `network.yaml`, and `pta.callers.allowed` of that service.

**The dashboards** 🔎. Jelastic installed them, and none of these rules covers them. In a private window, open
`https://$JCLOUD_HOST` followed by `/grafana`, `/jaeger`, `/prometheus`, `/kubernetes-dashboard`. Each must ask for a
password or a token before it shows anything; Jaeger and Prometheus have none of their own. From here:

```sh
for d in grafana/ jaeger/ jaeger/api/services prometheus/api/v1/targets kubernetes-dashboard/; do
  curl -s -o /dev/null -m 10 -L -w "$d %{http_code}\n" "https://$JCLOUD_HOST/$d"; done
kubectl get ingress -A                          # which Ingress serves which path
```

`jaeger/api/services` or `prometheus/api/v1/targets` answering 200 is open to anybody: traces may name clients' ids, and
Prometheus everything that runs. A password in front, on its Ingress ✏️:

```sh
ns=<its namespace>; ingress=<its name>
htpasswd -c auth operator                       # asks for the password; keep it in the password manager
kubectl -n $ns create secret generic dashboards-password --from-file=auth && rm auth
kubectl -n $ns annotate ingress $ingress nginx.ingress.kubernetes.io/auth-type=basic \
  nginx.ingress.kubernetes.io/auth-secret=dashboards-password nginx.ingress.kubernetes.io/auth-realm=Operhythm
curl -s -o /dev/null -w '%{http_code}\n' "https://$JCLOUD_HOST/jaeger/api/services"      # 401
```

Undo: the same `annotate` with `auth-type-`, `auth-secret-` and `auth-realm-`, each name whole. Not on an Ingress that also serves
`/kubernetes-dashboard`: its token and this password use the same header. An update of the add-on by Jelastic may take
the annotations away: look again after one.

## Routine

- **After each deployment**: section 1, then sign in once on the site concerned.
- **Every week**: the last backup under 6 hours old (section 8).
- **Every Monday morning**: the watcher's e-mail came (section 14). It did not: that is the alert.
- **Every month, once**: `kubectl exec deploy/pta-watch -- node dist/watch.mjs test`: the e-mail and the phone.
- **Every month**: `scripts/check-network.sh`, the dashboards' `curl` of section 16, the certificates' dates, `helm list`,
  GitHub's Dependabot alerts.
- **Every three months**: a backup restored beside the live database, with the key (section 8).
- **Before any upgrade of Zitadel or PostgreSQL**: one more backup, now (section 8). A new major version of PostgreSQL on the
  server: first in `pta-backup/Dockerfile`, whose tools must be as recent.
