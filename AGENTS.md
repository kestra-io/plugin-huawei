# Kestra Huawei Plugin

## What

Provides Kestra plugin tasks and shared abstractions for Huawei Cloud services under `io.kestra.plugin.huawei`.

## Why

Teams using Huawei Cloud need first-class Kestra integrations for storage, authentication, and future services without hand-rolling HTTP calls or managing SDK lifecycle themselves.

## How

### Architecture

Single-module plugin. Source packages under `io.kestra.plugin.huawei`:

- `io.kestra.plugin.huawei` — plugin-wide abstractions (`AbstractConnection`, `AbstractConnectionInterface`, `ConnectionUtils`, `TemporaryCredentialsConfig`); `proxy` property, `ConnectionUtils.HuaweiProxy`/`resolveProxy`/`httpConfig`
- `io.kestra.plugin.huawei.iam` — IAM authentication tasks (`GetTemporaryCredentials`)
- `io.kestra.plugin.huawei.obs` — OBS shared layer (`AbstractObs`, `AbstractObsObject`, `AbstractObsInterface`, `AbstractObsTrigger`, `AuthType`, `ListInterface`, `ObsUtils`, `ObsService`) and object tasks (`Upload`, `Download`, `List`, `Copy`, `Delete`, `DeleteList`, `CreateBucket`, `DeleteBucket`, `Downloads`, `Trigger`)
- `io.kestra.plugin.huawei.obs.models` — serializable output models (`ObsObject`)
- `io.kestra.plugin.huawei.dms.kafka` — DMS for Kafka tasks/triggers (`AbstractDmsKafka`, `DmsKafkaConnectionInterface`, `SaslMechanism`, `SerdeType`, `Produce`, `Consume`, `Trigger`, `RealtimeTrigger`)
- `io.kestra.plugin.huawei.dms.kafka.models` — DMS Kafka output models (`Message`)
- `io.kestra.plugin.huawei.dms.rocketmq` — DMS for RocketMQ tasks/triggers (`AbstractDmsRocketMq`, `DmsRocketMqConnectionInterface`, `RocketMqSerdeType`, `Publish`, `Consume`, `Trigger`, `RealtimeTrigger`)
- `io.kestra.plugin.huawei.dms.rocketmq.models` — DMS RocketMQ output models (`Message`)
- `io.kestra.plugin.huawei.dataarts` — DataArts Studio tasks (`AbstractDataArts`, `DataArtsConnectionInterface`, `DataArtsUtils`, `DataArtsService`, `DataArtsHttpClient`, `StartJobRun`, `GetJobRun`, `StopJobRun`)
- `io.kestra.plugin.huawei.dataarts.models` — DataArts output models (`JobRun`)
- `io.kestra.plugin.huawei.functiongraph` — FunctionGraph tasks (`AbstractFunctionGraph`, `FunctionGraphConnectionInterface`, `FunctionGraphUtils`, `FunctionGraphInvokeException`, `Invoke`)
- `io.kestra.plugin.huawei.koocli` — KooCLI tasks (`KooCLI`)
- `io.kestra.plugin.huawei.ces` — CES (Cloud Eye Service) tasks/trigger (`AbstractCes`, `AbstractCesTrigger`, `CesConnectionInterface`, `CesUtils`, `Dimension`, `Push`, `Query`, `Trigger`)
- `io.kestra.plugin.huawei.smn` — SMN (Simple Message Notification) task (`AbstractSmn`, `SmnConnectionInterface`, `SmnUtils`, `Publish`)
- `io.kestra.plugin.huawei.dli` — DLI (Data Lake Insight) task (`AbstractDli`, `DliConnectionInterface`, `DliUtils`, `DliService`, `Query`)
- `io.kestra.plugin.huawei.eventgrid` — EventGrid (EG) task (`AbstractEventGrid`, `EventGridConnectionInterface`, `EventGridUtils`, `PutEvents`)
- `io.kestra.plugin.huawei.dis` — DIS (Data Ingestion Service) tasks/triggers (`AbstractDis`, `AbstractDisTrigger`, `ConsumeOptionsInterface`, `DisConnectionInterface`, `DisUtils`, `DisService`, `DisWatermark`, `SerdeType`, `StartingPosition`, `PutRecords`, `Consume`, `Trigger`, `RealtimeTrigger`)
- `io.kestra.plugin.huawei.dis.models` — DIS output models (`Record`)
- `io.kestra.plugin.huawei.mrs` — MRS (MapReduce Service) tasks (`AbstractMrs`, `MrsConnectionInterface`, `MrsUtils`, `MrsService`, `ClusterType`, `LoginMode`, `SafeMode`, `JobType`, `CreateClusterAndSubmitJob`, `SubmitJob`, `DeleteCluster`)
- `io.kestra.plugin.huawei.mrs.models` — MRS input models (`JobConfig`, `NodeGroupConfig`)
- `io.kestra.plugin.huawei.geminidb` — GeminiDB for NoSQL (DynamoDB-Compatible API) tasks (`AbstractGeminiDb`, `PutItem`, `GetItem`, `DeleteItem`, `Query`, `Scan`)
- `io.kestra.plugin.huawei.swr` — SWR (Software Repository for Container) task (`AbstractSwr`, `SwrConnectionInterface`, `SwrUtils`, `GetAuthToken`)
- `io.kestra.plugin.huawei.rfs` — RFS (Resource Formation Service) tasks (`AbstractRfs`, `RfsConnectionInterface`, `RfsUtils`, `RfsService`, `Create`, `Delete`)

Infrastructure dependencies (Docker Compose services):

- `app` (`docker-compose.yml`) — Kestra application for manual plugin testing
- `rustfs` (`docker-compose-ci.yml`) — S3-compatible object storage for integration tests (ports 9000/9001, credentials minioadmin/minioadmin); started in CI by `.github/setup-unit.sh`, kept out of the production `docker-compose.yml`
- `kafka` (`docker-compose-ci.yml`) — KRaft-mode Kafka broker for DMS Kafka integration tests (port 9092, no auth)
- `rocketmq-namesrv` / `rocketmq-broker` (`docker-compose-ci.yml`) — Apache RocketMQ 4.9.4 for DMS RocketMQ integration tests (namesrv port 9876, broker port 10911); the 5.5.0 client is backward-compatible with the 4.x broker
- `dynamodb-local` (`docker-compose-ci.yml`) — `amazon/dynamodb-local` standing in for GeminiDB's DynamoDB-compatible data-plane API in unit tests (port 8000, in-memory, shared DB); started unconditionally by `.github/setup-unit.sh` so the default-path GeminiDB tests run without any env gate

### Key Plugin Classes

**Auth / IAM**

- `io.kestra.plugin.huawei.ConnectionUtils` — Static factory for Huawei Cloud SDK credentials (`projectCredentials`, `globalCredentials`) and clients (`iamClient`, `iamClientWithToken`); also exposes `exchangeForTemporaryCredentials(RunContext, TemporaryCredentialsConfig, region, endpointOverride)` which drives both the inline connection-layer exchange and the `GetTemporaryCredentials` task
- `io.kestra.plugin.huawei.TemporaryCredentialsConfig` — Nested configuration block for inline IAM credential exchange; holds `authMethod`, `iamToken` (TOKEN path), `username`/`password`/`domainName` (PASSWORD path), `scope`, `projectName`, `durationSeconds`; set as `temporaryCredentials` on any connection
- `io.kestra.plugin.huawei.iam.GetTemporaryCredentials` — **Escape-hatch task**: obtains short-lived STS credentials and exposes them as task outputs (`accessKeyId`, `secretAccessKey`, `securityToken`, `expirationTime`) for manual wiring into downstream tasks or external systems; delegates to `ConnectionUtils.exchangeForTemporaryCredentials`

**OBS**

- `io.kestra.plugin.huawei.obs.Upload` — Uploads a file from Kestra internal storage to OBS
- `io.kestra.plugin.huawei.obs.Download` — Downloads an OBS object into Kestra internal storage
- `io.kestra.plugin.huawei.obs.List` — Lists OBS objects with prefix/regexp filtering, full pagination
- `io.kestra.plugin.huawei.obs.Copy` — Server-side copy of an OBS object within or between buckets; `delete=true` for move semantics
- `io.kestra.plugin.huawei.obs.Delete` — Deletes a single OBS object by bucket/key (and optional versionId)
- `io.kestra.plugin.huawei.obs.DeleteList` — Batch-deletes all objects matching a prefix/regexp filter in chunks of 1000
- `io.kestra.plugin.huawei.obs.CreateBucket` — Creates an OBS bucket; idempotent if the caller already owns it
- `io.kestra.plugin.huawei.obs.DeleteBucket` — Deletes an empty OBS bucket; idempotent by default (`errorOnMissing=false`) if the bucket is absent
- `io.kestra.plugin.huawei.obs.Downloads` — Lists matching objects, downloads each to Kestra storage, applies NONE/DELETE/MOVE action
- `io.kestra.plugin.huawei.obs.Trigger` — Polling trigger that fires when new objects appear in a bucket; applies action after download to avoid re-triggering

**DMS for Kafka**

- `io.kestra.plugin.huawei.dms.kafka.Produce` — Sends messages to a DMS Kafka topic; supports STRING/JSON/BINARY serialization and per-record header/partition overrides
- `io.kestra.plugin.huawei.dms.kafka.Consume` — Polls a DMS Kafka topic until `maxRecords`/`maxDuration`; writes ION to internal storage; commits offsets on exit
- `io.kestra.plugin.huawei.dms.kafka.Trigger` — Polling trigger delegating to `Consume`; fires when new records are found
- `io.kestra.plugin.huawei.dms.kafka.RealtimeTrigger` — Persistent consumer; fires one execution per record; `kill()`/`stop()` via `AtomicBoolean + CountDownLatch + consumer.wakeup()`

**DMS for RocketMQ**

- `io.kestra.plugin.huawei.dms.rocketmq.Publish` — Sends messages to a DMS RocketMQ topic via `DefaultMQProducer`; supports STRING/JSON body serialization
- `io.kestra.plugin.huawei.dms.rocketmq.Consume` — Pull-mode loop until `maxRecords`/`maxDuration`; writes ION to internal storage
- `io.kestra.plugin.huawei.dms.rocketmq.Trigger` — Polling trigger delegating to `Consume`; fires when new messages are found
- `io.kestra.plugin.huawei.dms.rocketmq.RealtimeTrigger` — Push consumer via `DefaultMQPushConsumer`; fires one execution per message; stops via `CountDownLatch`

**DataArts Studio**

- `io.kestra.plugin.huawei.dataarts.StartJobRun` — Triggers an on-demand DataArts Factory (DLF) job run by creating a **supplement-data (PatchData) instance** via `POST /v2/{project_id}/factory/supplement-data`, then polling `GET .../supplement-data?name=<runName>` until terminal. The caller chooses the instance `name` (`runName`, generated as `kestra_<jobName>_<random>` when unset), which removes run-immediate's resolve-the-new-instance race. Semantics are a date-range backfill (`startDate`/`endDate`, both defaulting to today UTC): a single-day range is the equivalent of "run now" for a date-parameterised job. No `jobParams` — the supplement-data API takes no runtime parameters
- `io.kestra.plugin.huawei.dataarts.GetJobRun` — Fetches status and metadata of a DataArts Factory job run by `instanceId` or resolves the latest instance when `instanceId` is omitted
- `io.kestra.plugin.huawei.dataarts.StopJobRun` — Cancels a supplement-data run by `runName` via `POST /v2/{project_id}/factory/supplement-data/{instance_name}/stop`; optionally polls until terminal. Only runs created by `StartJobRun` can be stopped — there is no API to stop a plain job instance, so console-triggered runs are out of reach
- `io.kestra.plugin.huawei.dataarts.DataArtsHttpClient` — Per-run `AutoCloseable` OkHttp transport (`connectTimeout` 10 s, `callTimeout` 30 s) returning a `Response(statusCode, body)`; optional Basic-authenticated HTTP proxy (unresolved `InetSocketAddress`, so OkHttp falls back to the proxy host's other addresses; a rejected credential on a multi-address host arrives as a suppressed exception of the first route's failure and `send()` digs it out); the proxy authenticator answers proxy/CONNECT challenges only (never a target's 407 inside the TLS tunnel) and throws on a second challenge, so a rejected credential on HTTP or HTTPS becomes an `IllegalStateException` naming the proxy `host:port`; the authenticator is always installed when a proxy is set — without a username it ignores OkHttp's preemptive call and fails a real proxy/CONNECT 407 with a "requires authentication — set proxy.username and proxy.password" message (one shared message helper). Redirects are never followed (`followRedirects`/`followSslRedirects` off: OkHttp copies `Proxy-Authorization` onto the redirected request, which would hand the proxy password to the target), and a 407 on an HTTPS request is the target's own (the proxy's raises from the authenticator) so it is returned as an ordinary `Response`
- `io.kestra.plugin.huawei.dataarts.DataArtsService` — Static REST helpers for the DataArts Factory **V2** API (`/v2/{project_id}/factory/...`); uses `AKSKSigner.getInstance().sign(request, credentials)` from the SDK core for HMAC-SHA256 signing; OkHttp (`DataArtsHttpClient`) for transport
- `io.kestra.plugin.huawei.dataarts.DataArtsUtils` — Static endpoint resolution (`endpointOverride` → region-derived `https://dayu.<region>.myhuaweicloud.com` → throws); mirrors `ObsUtils`

**FunctionGraph**

- `io.kestra.plugin.huawei.functiongraph.Invoke` — Synchronously invokes a FunctionGraph function; sends optional `functionPayload` as the event body; stores response in Kestra internal storage; throws `FunctionGraphInvokeException` on function-level errors (status=1) or HTTP errors
- `io.kestra.plugin.huawei.functiongraph.AbstractFunctionGraph` — Base class extending `AbstractConnection`; builds `FunctionGraphClient` using `FunctionGraphRegion.valueOf(region)` (with fallback to `withEndpoint` for unknown regions) or direct `endpointOverride`; validates AK/SK completeness
- `io.kestra.plugin.huawei.functiongraph.FunctionGraphUtils` — Static endpoint resolution (`endpointOverride` → region+suffix-derived → throws); supports `endpointSuffix` for EU sovereign cloud (`myhuaweicloud.eu`)
- `io.kestra.plugin.huawei.functiongraph.FunctionGraphInvokeException` — Unchecked exception for function-level and HTTP-level invocation failures

**KooCLI**

- `io.kestra.plugin.huawei.koocli.KooCLI` — Runs arbitrary `hcloud` CLI commands in a container (default `ubuntu:26.04`); injects AK/SK, region, and security token as env vars, then writes a `default` profile via a guarded `hcloud configure set` step that references them by shell name so secrets never reach argv or logs; auto-installs `hcloud` when absent (two guarded bootstrap steps: curl, then the install script chosen by the 3-tier `resolveInstallScriptUrl(...)`); supports `temporaryCredentials` inline exchange; returns `ScriptOutput` with `vars`, `outputFiles`, `exitCode`

**CES (Cloud Eye Service)**

- `io.kestra.plugin.huawei.ces.Push` — Pushes custom metric datapoints via `createMetricData`; namespace must NOT use the reserved `SYS.` prefix; chunks batches over 10 datapoints (CES per-request cap)
- `io.kestra.plugin.huawei.ces.Query` — Queries metric statistics via `showMetricData`; requires 1 to 3 dimensions (CES mandates at least one, `dim.0`, to identify the resource instance); `window` (default `PT1H`) is converted to `from`/`to` epoch-millisecond bounds ending now; returns `series` sorted by timestamp ascending, capped at `Query.MAX_SERIES_SIZE` (1440) most-recent datapoints to bound memory when `period=RAW`
- `io.kestra.plugin.huawei.ces.Trigger` — Polling trigger delegating to `Query`; fires when at least one *new* datapoint is found (optionally matching `threshold`/`comparisonOperator`, default `GREATER_THAN`); persists a watermark (last-seen datapoint timestamp) in the flow's namespace KV Store (`runContext.namespaceKv(namespace)`, key `ces_trigger_watermark_<flowId>_<triggerId>`) so overlapping `window`/`interval` combinations never re-fire on the same datapoint
- `io.kestra.plugin.huawei.ces.AbstractCes` — Base class extending `AbstractConnection`; builds `CesClient` using `CesRegion.valueOf(region)` (with fallback to `withEndpoint` for unknown regions) or direct `endpointOverride`; validates AK/SK completeness
- `io.kestra.plugin.huawei.ces.AbstractCesTrigger` — Connection-aware base for CES triggers extending `AbstractTrigger` and implementing `CesConnectionInterface`; holds the shared connection + endpoint properties (mirrors `AbstractObsTrigger`) so `Trigger` (and any future CES trigger) inherits them instead of re-declaring each one
- `io.kestra.plugin.huawei.ces.CesUtils` — Static endpoint resolution (`endpointOverride` → region+suffix-derived → throws) plus `service.item` namespace format validation (`validateNamespaceFormat`, `validateCustomNamespace`)
- `io.kestra.plugin.huawei.ces.Dimension` — Shared `name`/`value` pair used by both `Push` (per-metric dimensions) and `Query`/`Trigger` (resource-identifying dimensions), mapped to CES's `dim.0`/`dim.1`/`dim.2` query parameters as `name,value` strings

**SMN (Simple Message Notification)**

- `io.kestra.plugin.huawei.smn.Publish` — Publishes exactly one message to an SMN topic via `publishMessage`, the Huawei Cloud equivalent of `io.kestra.plugin.aws.sns.Publish`; requires exactly one of `message` (plain text), `messageStructure` (per-protocol `Property<Map<String, Object>>`, serialized to the JSON string SMN expects), or `messageTemplateName` (+ `tags` to fill its placeholders); `subject` applies only to `email` subscriptions; optional `messageAttributes` (name/type/value, only `STRING` type currently supported) and `timeToLive` (`Property<Integer>` seconds, validated to SMN's 1–86400 range, sent to the SDK as a String); wraps `ServiceResponseException`/`SdkException` with actionable messages (`remediationHint` maps `SMN.0076`/`0027`/`0021` to console-specific next steps) and returns `Output(messageId, requestId)`
- `io.kestra.plugin.huawei.smn.AbstractSmn` — Base class extending `AbstractConnection`; builds `SmnClient` using the CES-style suffix-first endpoint ordering: `endpointOverride` → explicit `endpointSuffix` (forces suffix-derived resolution even for regions in the SDK enum) → `SmnRegion.valueOf(region)` → region-derived fallback; fails fast requiring `projectId` whenever a custom endpoint is used (SMN v2 APIs embed `{project_id}` in the request path)
- `io.kestra.plugin.huawei.smn.SmnUtils` — Static endpoint resolution (`endpointOverride` → region+suffix-derived → throws) plus `requireProjectIdForCustomEndpoint` validation

**DLI (Data Lake Insight)**

- `io.kestra.plugin.huawei.dli.Query` — Huawei Cloud equivalent of `io.kestra.plugin.aws.athena.Query`; submits a SQL statement via `createSqlJob`, polls `showSqlJobStatus` until terminal (`FINISHED`/`FAILED`/`CANCELLED`), then handles the result per `fetchType`: `STORE` (default) submits an `export-result` job to OBS and reads the exported newline-delimited JSON back into ION in Kestra internal storage; `FETCH`/`FETCH_ONE` read directly from `previewSqlJobResult` (hard-capped at 1000 rows); `NONE` returns immediately after the job completes. Non-`QUERY` job types (`DDL`/`INSERT`/`DCL`/…) never fetch a result set regardless of `fetchType`. Overrides `kill()` to cancel the in-flight DLI job (query or export) via `cancelSqlJob`
- `io.kestra.plugin.huawei.dli.AbstractDli` — Base class extending `AbstractConnection`; builds `DliClient` using the CES-style suffix-first endpoint ordering: `endpointOverride` → explicit `endpointSuffix` (forces suffix-derived resolution even for regions in the SDK enum) → `DliRegion.valueOf(region)` → region-derived fallback; fails fast requiring `projectId` whenever a custom endpoint is used (DLI v1 APIs embed `{project_id}` in the request path)
- `io.kestra.plugin.huawei.dli.DliUtils` — Static endpoint resolution (`endpointOverride` → region+suffix-derived → throws) plus `requireProjectIdForCustomEndpoint` validation
- `io.kestra.plugin.huawei.dli.DliService` — Static SQL-job helpers: submit, poll-until-terminal, preview, export-result submission, best-effort `cancelQuietly`, and the OBS read-back that parses exported ND-JSON into ION

**EventGrid (EG)**

- `io.kestra.plugin.huawei.eventgrid.PutEvents` — Huawei Cloud equivalent of `io.kestra.plugin.aws.eventbridge.PutEvents`; publishes one or more CloudEvents-1.0 events to an EventGrid custom channel via `putEvents`; `events` accepts either an inline list or a `kestra://` internal storage URI of ION-serialized events; auto-generates `id` (random UUID) and defaults `specversion` to `1.0` when omitted; writes per-event `index`/`eventId`/`errorCode`/`errorMsg` results to internal storage as ION; throws when `failOnUnsuccessfulEvents` (default `true`) and at least one event is rejected, otherwise reports `WARNING` on partial failure; always sends the whole `events` list in a single request (EG's per-request batch cap is undocumented, so no chunking is attempted)
- `io.kestra.plugin.huawei.eventgrid.AbstractEventGrid` — Base class extending `AbstractConnection`; builds `EgClient` using the CES-style suffix-first endpoint ordering: `endpointOverride` → explicit `endpointSuffix` (forces suffix-derived resolution even for regions in the SDK enum) → `EgRegion.valueOf(region)` → region-derived fallback; fails fast requiring `projectId` whenever a custom endpoint is used (EG v1 APIs embed `{project_id}` in the request path)
- `io.kestra.plugin.huawei.eventgrid.EventGridUtils` — Static endpoint resolution (`endpointOverride` → region+suffix-derived → throws) plus `requireProjectIdForCustomEndpoint` validation

**DIS (Data Ingestion Service)**

- `io.kestra.plugin.huawei.dis.PutRecords` — Writes a batch of records to a stream via `sendRecords` (wraps `PutRecordsRequest`), the Huawei Cloud equivalent of `io.kestra.plugin.aws.kinesis.PutRecords`; accepts inline maps or a `kestra://` ION file via `io.kestra.core.models.property.Data`/`Data.From`; each record needs `data` and either `partitionKey` or `partitionId` (+ optional `explicitHashKey`); chunks batches to DIS's 500-record/5 MB-per-request limits and fails fast on any single record over 1 MB; DIS can reject individual records within an HTTP 200 response, so `failedRecordCount` and the `uri` output (per-record results) surface partial failures, and `failOnUnsuccessfulRecords` (default `true`) fails the task on any rejection
- `io.kestra.plugin.huawei.dis.Consume` — One-shot task reading every partition of a stream (or a single `partitionId`) via `consumeRecords`/`showCursor`; loops round-robin across partitions until `maxRecords`/`maxDuration` or a full round returns zero records (caught up); always starts from `startingPosition` (`TRIM_HORIZON` default/`LATEST`/`AT_TIMESTAMP`) since it has no persisted state across executions; writes ND-decoded records to ION at `uri`
- `io.kestra.plugin.huawei.dis.Trigger extends AbstractDisTrigger` — Polling trigger delegating to `Consume`'s shared `poll(...)` helper; persists a per-partition sequence-number watermark in the flow's namespace KV Store (key `dis_trigger_watermark_<flowId.length()>_<flowId>_<triggerId>`) so overlapping polls never re-deliver a record
- `io.kestra.plugin.huawei.dis.RealtimeTrigger extends AbstractDisTrigger` — Persistent poll loop across every partition; fires one execution per record; persists the same KV Store watermark after each non-empty batch so a restart resumes near where it left off instead of re-reading the whole stream; `kill()`/`stop()` via `AtomicBoolean` + `CountDownLatch`
- `io.kestra.plugin.huawei.dis.AbstractDis` — Base class extending `AbstractConnection`; delegates client construction to `DisService.buildClient(...)` (suffix-first endpoint ordering, mirrors `AbstractDli`/`AbstractSmn`; fails fast requiring `projectId` on a custom endpoint — DIS v2 APIs embed `{project_id}` in the request path)
- `io.kestra.plugin.huawei.dis.AbstractDisTrigger` — Connection-aware base for both DIS triggers; holds the shared connection/endpoint properties and the same `client(RunContext)` factory (via `DisService.buildClient`) so `Trigger` and `RealtimeTrigger` inherit them instead of re-declaring each one
- `io.kestra.plugin.huawei.dis.DisService` — Package-private static helpers: `buildClient(...)` (shared by both base classes), `listPartitionIds(...)` (paginated via `hasMorePartitions`), `cursorFor(...)` (resolves a partition cursor from `startingPosition`/`startingTimestamp`, or resumes `AFTER_SEQUENCE_NUMBER` when a watermark is supplied)
- `io.kestra.plugin.huawei.dis.DisWatermark` — Package-private KV Store helpers shared by `Trigger` and `RealtimeTrigger`: builds the length-prefixed watermark key and reads/writes the per-partition sequence-number map
- `io.kestra.plugin.huawei.dis.DisUtils` — Static endpoint resolution (`endpointOverride` → region+suffix-derived → throws) plus **two** project-id guards: `requireProjectIdForCustomEndpoint` (explicit `endpointOverride`/`endpointSuffix`) and `requireProjectIdForRegionNotInSdkEnum` (region absent from `DisRegion`) — see Local rules for why both are needed
- `io.kestra.plugin.huawei.dis.SerdeType` — `STRING`/`JSON`/`BINARY` serialization for the record `data` payload, applied before/after DIS's own base64 wire encoding
- `io.kestra.plugin.huawei.dis.StartingPosition` — `TRIM_HORIZON`/`LATEST`/`AT_TIMESTAMP`, mirroring DIS's `ShowCursorRequest.CursorTypeEnum` subset relevant to a first read

**MRS (MapReduce Service)**

- `io.kestra.plugin.huawei.mrs.CreateClusterAndSubmitJob` — Huawei Cloud equivalent of `io.kestra.plugin.aws.emr.CreateClusterAndSubmitSteps`; routes to the MRS V2 `createCluster` API (cluster-only) when `steps` is empty/omitted, or to the MRS V2 `runJobFlow` API (create cluster + queue job `steps` in one request) when `steps` is non-empty — `runJobFlow` requires a non-empty `steps` field, so a cluster-only creation always uses `createCluster` instead. Models MRS's own (richer) property surface rather than reusing EMR field names: cluster identity (`clusterName`/`clusterVersion`/`clusterType`/`components`), VPC/subnet placement, per-role `nodeGroups`, and either a node root password (`loginMode=PASSWORD`) or a key pair (`loginMode=PUBLICKEY`), plus a mandatory MRS Manager `managerAdminPassword`. Billing is hardcoded to pay-per-use (`postPaid`) — prepaid is not exposed. `wait` (default `true`) polls cluster status via the V1 `showClusterDetails` API until `running`/failure, then best-effort resolves submitted steps' job IDs (via V2 `showJobExeListNew`, matched by job name and a submission-time watermark) since neither `createCluster` nor `runJobFlow`'s response returns job IDs, only the new `clusterId`. Does not override `kill()`: the created cluster is a long-lived infrastructure resource, not an ephemeral job owned by this task — use `DeleteCluster` to tear it down
- `io.kestra.plugin.huawei.mrs.SubmitJob` — Huawei Cloud equivalent of `io.kestra.plugin.aws.emr.SubmitSteps`, adapted to MRS's one-job-per-call `createExecuteJob` API (singular, unlike EMR's multi-step batch submission); submits a single `job` (`JobConfig`) to an existing, running cluster; `wait` (default `true`) polls `showSingleJobExe` until `FINISHED`/failure. Overrides `kill()` to cancel the in-flight job via `stopJob` — the job is a Kestra-owned cancellable unit of work, unlike the parent cluster
- `io.kestra.plugin.huawei.mrs.DeleteCluster` — Huawei Cloud equivalent of `io.kestra.plugin.aws.emr.DeleteCluster`; calls the MRS V1 `deleteCluster` API (deletion is asynchronous; the cluster transitions to `terminating`)
- `io.kestra.plugin.huawei.mrs.AbstractMrs` — Base class extending `AbstractConnection`; builds **two** SDK clients since MRS V2 has no cluster-detail or delete-cluster endpoint: a V2 `MrsClient` (job submission/status/cancellation, cluster+job creation) via `client(RunContext)`, and a V1 `MrsClient` (cluster status/deletion) via `clientV1(RunContext)` — both resolve to the same host (`mrs.<region>.myhuaweicloud.com`) using the CES-style suffix-first endpoint ordering, so a shared generic `buildClient` helper parameterizes only the region-enum class (`v1.region.MrsRegion` vs `v2.region.MrsRegion`) per client version; fails fast requiring `projectId` whenever a custom endpoint is used (MRS APIs embed `{project_id}` in the request path)
- `io.kestra.plugin.huawei.mrs.MrsUtils` — Static endpoint resolution (`endpointOverride` → region+suffix-derived → throws) plus `requireProjectIdForCustomEndpoint` validation
- `io.kestra.plugin.huawei.mrs.MrsService` — Static cluster/job polling helpers shared between `CreateClusterAndSubmitJob` and `SubmitJob`: `pollClusterUntilTerminal` (V1 `showClusterDetails`), `pollJobUntilTerminal` (V2 `showSingleJobExe`), `resolveStepJobIds` (V2 `showJobExeListNew`, best-effort), and `cancelJobQuietly` (V2 `stopJob`, never throws)
- `io.kestra.plugin.huawei.mrs.models.JobConfig` — Shared job-step model (`jobType`, `jobName`, `arguments`, `properties`) used by both `CreateClusterAndSubmitJob`'s `steps` list and `SubmitJob`'s single `job`
- `io.kestra.plugin.huawei.mrs.models.NodeGroupConfig` — Per-role node group sizing (`groupName`, `nodeNum`, `nodeSize`, root/data volume type+size, `dataVolumeCount`) used by `CreateClusterAndSubmitJob`'s `nodeGroups` list

**GeminiDB for NoSQL (DynamoDB-Compatible API)**

- `io.kestra.plugin.huawei.geminidb.PutItem` — Upserts an item (`item` map) into a table; Huawei Cloud GeminiDB equivalent of `io.kestra.plugin.aws.dynamodb.PutItem`; `VoidOutput`
- `io.kestra.plugin.huawei.geminidb.GetItem` — Retrieves a single item by `key`; returns an empty `row` map (not an error) when the key doesn't match any item
- `io.kestra.plugin.huawei.geminidb.DeleteItem` — Deletes a single item by `key`; no condition expression, `VoidOutput` (matches `io.kestra.plugin.aws.dynamodb.DeleteItem`, which also doesn't request `ReturnValues`)
- `io.kestra.plugin.huawei.geminidb.Query` — Queries via `keyConditionExpression` + `expressionAttributeValues`, optional `filterExpression`; bounded `limit` (1-1000, default 100); `fetchType` (`STORE` default/`FETCH`/`FETCH_ONE`/`NONE`) → `FetchOutput`. Reads a single response page — does not follow `LastEvaluatedKey` — and logs an INFO message when the response was truncated
- `io.kestra.plugin.huawei.geminidb.Scan` — Scans a table with optional `filterExpression` + `expressionAttributeValues`; same bounded `limit`/`fetchType`/truncation-logging behavior as `Query`
- `io.kestra.plugin.huawei.geminidb.AbstractGeminiDb` — Base class extending `AbstractConnection`; builds a `DynamoDbClient` (AWS SDK v2) via `.endpointOverride(URI)` pointed at the mandatory `endpoint` property (a per-instance connection address — GeminiDB has no region-derived host, unlike every other Huawei service in this plugin) and `StaticCredentialsProvider` (`AwsBasicCredentials` only — `securityToken`/`temporaryCredentials` are rejected up front, see Local rules); `region` is required by the SDK's SigV4 signer but is signing-only and defaults to a placeholder (`cn-north-1`) — it has no effect on request routing; also holds the ported AWS-`AttributeValue`⇄`Object` conversion helpers and the shared `fetchOutputs`/`warnIfTruncated` logic used by `Query`/`Scan`

**SWR (Software Repository for Container)**

- `io.kestra.plugin.huawei.swr.GetAuthToken` — Huawei Cloud equivalent of `io.kestra.plugin.aws.ecr.GetAuthToken`; fetches a short-lived Docker/OCI registry credential via `createSecret`; prefers decoding `auths.<registry-host>.auth` (base64 `username:password`) over parsing the human-readable `X-Swr-Dockerlogin` header, falling back to the header only when `auths` is empty; returns `Output(username, password [EncryptedString], registry, expiry)`. Optional `projectName` (SWR `projectname` query param) defaults to `region`
- `io.kestra.plugin.huawei.swr.AbstractSwr` — Base class extending `AbstractConnection`; builds `SwrClient` using the CES-style suffix-first endpoint ordering: `endpointOverride` → explicit `endpointSuffix` (forces suffix-derived resolution even for regions in the SDK enum) → `SwrRegion.valueOf(region)` → region-derived fallback; fails fast requiring AK/SK completeness — **no** `projectId` fail-fast on a custom endpoint (see Local rules)
- `io.kestra.plugin.huawei.swr.SwrUtils` — Static endpoint resolution (`endpointOverride` → region+suffix-derived → throws); no `requireProjectIdForCustomEndpoint` (createSecret's path has no `{project_id}` segment)

**RFS (Resource Formation Service)**

- `io.kestra.plugin.huawei.rfs.Create` — Creates an RFS stack if it doesn't exist, otherwise deploys an update; the Huawei Cloud equivalent of `io.kestra.plugin.aws.cloudformation.Create`, adapted to RFS's Terraform/HCL model. Requires exactly one template source (`templateBody` inline / `templateUri` on OBS) and allows at most one variables source (`vars` map / `varsBody` inline tfvars / `varsUri` on OBS); probes existence via `getStackMetadata` (404 ⇒ absent), then calls `createStack` (first deploy) or `deployStack` (update, requiring a `Client-Request-Id` UUID header) — both are asynchronous and return a `deploymentId`. When `wait` is `true` (default), polls `getStackMetadata` until terminal; only `DEPLOYMENT_COMPLETE` counts as success — `CREATION_COMPLETE` (shell created but never deployed), `ROLLBACK_COMPLETE`, `DEPLOYMENT_FAILED`, and `ROLLBACK_FAILED` all throw. On success, fetches `listStackOutputs` (paginated) and returns them as a `Map<String, String>`; RFS returns sensitive outputs as the literal string `<sensitive>`
- `io.kestra.plugin.huawei.rfs.Delete` — Deletes an RFS stack; idempotent by default (`errorOnMissing=false`) if the stack is already absent (HTTP 404 on probe). When `wait` is `true` (default), polls `getStackMetadata` until the stack disappears (RFS has no `DELETION_COMPLETE` status — a deleted stack simply 404s) or reaches `DELETION_FAILED`, which throws
- `io.kestra.plugin.huawei.rfs.AbstractRfs` — Base class extending `AbstractConnection`; builds an `AosClient` using the CES-style suffix-first endpoint ordering (`endpointOverride` → explicit `endpointSuffix` → `AosRegion.valueOf(region)` → region-derived fallback); fails fast requiring `projectId` whenever a custom endpoint is used (RFS v1 APIs embed `{project_id}` in the request path); holds the shared `stackName`/`wait`/`maxDuration`/`interval` properties used by both `Create` and `Delete`
- `io.kestra.plugin.huawei.rfs.RfsConnectionInterface` — Mirrors `DliConnectionInterface`: `endpointOverride`/`endpointSuffix` connection properties
- `io.kestra.plugin.huawei.rfs.RfsUtils` — Static endpoint resolution (`endpointOverride` → region+suffix-derived → throws) plus `requireProjectIdForCustomEndpoint` validation
- `io.kestra.plugin.huawei.rfs.RfsService` — Package-private static helpers: `probe`/`create`/`deploy`/`delete`/`listOutputs`, and the two terminal-state poll loops (`pollUntilDeployTerminal`, `pollUntilDeleted`) shared by `Create` and `Delete`

### Inline Temporary Credentials

The preferred way to use short-lived credentials is the `temporaryCredentials` nested block on any OBS (or future) task. Set it on each task and that task obtains fresh STS credentials without manual output wiring:

```yaml
tasks:
  - id: upload
    type: io.kestra.plugin.huawei.obs.Upload
    region: eu-west-101
    temporaryCredentials:
      authMethod: PASSWORD
      username: my-iam-user
      password: "{{ secret('HUAWEI_IAM_PASSWORD') }}"
      domainName: my-account-domain
      durationSeconds: 3600
    bucket: my-bucket
    from: "{{ inputs.file }}"
    key: uploads/data.csv
```

The `GetTemporaryCredentials` task is an escape hatch for the rare cases where you need the raw credential values in subsequent steps or external systems.

**Limitation:** the exchange runs once per task execution. For `RealtimeTrigger` or long-running `Consume` tasks that outlive `durationSeconds`, the temporary credentials will expire mid-run. Use long-lived AK/SK properties or schedule a refresh externally in that case.

### Connection-Layer Credential Exchange

`AbstractConnectionInterface.huaweiClientConfig(RunContext)` checks for `temporaryCredentials` before falling back to static AK/SK properties. The exchange path:

1. `huaweiClientConfig` renders `temporaryCredentials` as `TemporaryCredentialsConfig`
2. Delegates to `ConnectionUtils.exchangeForTemporaryCredentials(runContext, config, region, endpointOverride)`
3. For PASSWORD method: `IamClient.keystoneCreateUserTokenByPassword(...)` (`POST /v3/auth/tokens`) → returns `X-Subject-Token` via the typed `KeystoneCreateUserTokenByPasswordResponse#getXSubjectToken()`. The client is built with a well-formed placeholder AK/SK: the endpoint ignores the SDK's request signature (it's an unauthenticated Keystone login), but `AKSKSigner` still rejects a blank credential client-side.
4. For both methods: `IamClient.createTemporaryAccessKeyByToken(...)` → STS credential in response body
5. Returns `HuaweiClientConfig` populated with the temporary AK/SK + security token

A second overload `huaweiClientConfig(RunContext, String iamEndpointOverride)` accepts an IAM endpoint override; `null` uses the production endpoint derived from `region`. Tests use this overload to redirect IAM calls to WireMock.

### Shared OBS Layer

- `AbstractObs extends AbstractConnection implements AbstractObsInterface` — holds `endpointOverride`, `pathStyleAccess`, `authType`; exposes `protected ObsClient client(RunContext)` factory
- `AbstractObsTrigger extends AbstractTrigger implements AbstractConnectionInterface, AbstractObsInterface` — mirrors `AbstractObs` for triggers; holds all connection fields (including `temporaryCredentials`) and the same `client(RunContext)` factory
- `AbstractObsObject extends AbstractObs` — adds `bucket` property shared by all single-object tasks
- `ObsUtils` — static endpoint resolution (override → region-derived → throws)
- `ObsService` — static helpers: `buildClient(...)` (shared client factory for tasks and Trigger), `download(...)` (buffers via temp file → internal storage), and `list(...)` (paginated, optional regexp filter)
- `AuthType` enum — `OBS` / `V2` / `V4` wrapping SDK `AuthTypeEnum`; use `V2` for MinIO/S3-compatible endpoints
- `ListInterface` — shared property schema (`prefix`, `delimiter`, `marker`, `maxKeys`, `regexp`) implemented by List, DeleteList, Downloads, and Trigger
- `ActionInterface` — shared post-download action schema (`action` enum: NONE/DELETE/MOVE; `moveTo.bucket`, `moveTo.keyPrefix`) implemented by Downloads and Trigger

### Integration Tests

**OBS integration tests** require an S3-compatible server (RustFS). Start it with:

```bash
docker compose -f docker-compose-ci.yml up -d rustfs
```

Then run:

```bash
OBS_TESTS=true ./gradlew test
```

**DMS Kafka integration tests** require a Kafka broker:

```bash
docker compose -f docker-compose-ci.yml up -d kafka
DMS_KAFKA_TESTS=true DMS_KAFKA_BOOTSTRAP_SERVERS=localhost:9092 ./gradlew test
```

**DMS RocketMQ integration tests** require RocketMQ namesrv and broker:

```bash
docker compose -f docker-compose-ci.yml up -d rocketmq-namesrv rocketmq-broker
DMS_ROCKETMQ_TESTS=true DMS_ROCKETMQ_NAME_SERVER=localhost:9876 ./gradlew test
```

All tests above are guarded by environment variable gates (`@EnabledIfEnvironmentVariable`) so they are skipped unless the matching gate variable is set.

**GeminiDB tests** run against DynamoDB Local (GeminiDB's DynamoDB-compatible data-plane API has no Huawei-specific test double, but DynamoDB Local speaks the exact same wire protocol) and require **no env gate** — they always run as part of the default-path suite:

```bash
docker compose -f docker-compose-ci.yml up -d dynamodb-local
./gradlew test
```

Point at a real GeminiDB instance instead by setting `GEMINIDB_TEST_ENDPOINT` (plus `GEMINIDB_TEST_ACCESS_KEY`, `GEMINIDB_TEST_SECRET_KEY`, `GEMINIDB_TEST_REGION`). Against a real instance those two credential variables are the **database account**, not IAM: `GEMINIDB_TEST_ACCESS_KEY=rwuser` and `GEMINIDB_TEST_SECRET_KEY=<instance admin password>` (see Local rules). A separate `GEMINIDB_TESTS=true` gate is reserved for any future live-cloud-only test; none exists yet since DynamoDB Local already exercises the same code path.

To run OBS tests against a live Huawei Cloud OBS endpoint instead of local RustFS, set `OBS_TEST_ENDPOINT` (plus `OBS_TEST_ACCESS_KEY`, `OBS_TEST_SECRET_KEY`, `OBS_TEST_AUTH_TYPE`, `OBS_TEST_PATH_STYLE`, and optionally `OBS_TEST_BUCKET` to reuse a pre-created bucket).

IAM/WireMock tests run without any env gate:

```bash
./gradlew test
```

In CI, `.github/setup-unit.sh` decides the target:

- When the org secrets `HUAWEI_ACCESS_KEY` / `HUAWEI_SECRET_ACCESS_KEY` are present (provisioned by `kestra-io/flows-engineering`, `terraform/huawei-unittest.tf`; visibility `all` for `kestra-io/plugin-*`), it points the tests at **real Huawei Cloud OBS** (region `eu-west-101`, pre-created bucket `kestra-unit-test`) by exporting the `OBS_TEST_*` variables and the gate to `$GITHUB_ENV`. Because the IAM user uses that single bucket, `CreateBucketTest`/`DeleteBucketTest` self-skip (via `OBS_TEST_BUCKET`) and the rest rely on per-test prefix isolation.
- Otherwise (e.g. fork PRs without secret access), it falls back to local S3-compatible **RustFS** via `docker compose -f docker-compose-ci.yml up -d rustfs`.

The reusable `plugins.yml` workflow exposes all GitHub secrets as env vars (via `secrets-to-env-action`) before running `setup-unit.sh`, which is how the script reads the `HUAWEI_*` secrets.

### Project Structure

```
plugin-huawei/
├── src/main/java/io/kestra/plugin/huawei/
│   ├── AbstractConnection.java
│   ├── AbstractConnectionInterface.java
│   ├── ConnectionUtils.java
│   ├── TemporaryCredentialsConfig.java
│   ├── dms/
│   │   ├── kafka/
│   │   │   ├── AbstractDmsKafka.java
│   │   │   ├── Consume.java
│   │   │   ├── DmsKafkaConnectionInterface.java
│   │   │   ├── Produce.java
│   │   │   ├── RealtimeTrigger.java
│   │   │   ├── SaslMechanism.java
│   │   │   ├── SerdeType.java
│   │   │   ├── Trigger.java
│   │   │   ├── package-info.java
│   │   │   └── models/
│   │   │       └── Message.java
│   │   └── rocketmq/
│   │       ├── AbstractDmsRocketMq.java
│   │       ├── Consume.java
│   │       ├── DmsRocketMqConnectionInterface.java
│   │       ├── Publish.java
│   │       ├── RealtimeTrigger.java
│   │       ├── RocketMqSerdeType.java
│   │       ├── Trigger.java
│   │       ├── package-info.java
│   │       └── models/
│   │           └── Message.java
│   ├── dataarts/
│   │   ├── AbstractDataArts.java
│   │   ├── DataArtsConnectionInterface.java
│   │   ├── DataArtsHttpClient.java
│   │   ├── DataArtsService.java
│   │   ├── DataArtsUtils.java
│   │   ├── GetJobRun.java
│   │   ├── StartJobRun.java
│   │   ├── StopJobRun.java
│   │   ├── package-info.java
│   │   └── models/
│   │       ├── JobRun.java
│   │       └── SupplementDataRun.java
│   ├── functiongraph/
│   │   ├── AbstractFunctionGraph.java
│   │   ├── FunctionGraphConnectionInterface.java
│   │   ├── FunctionGraphInvokeException.java
│   │   ├── FunctionGraphUtils.java
│   │   ├── Invoke.java
│   │   └── package-info.java
│   ├── koocli/
│   │   ├── KooCLI.java
│   ├── ces/
│   │   ├── AbstractCes.java
│   │   ├── AbstractCesTrigger.java
│   │   ├── CesConnectionInterface.java
│   │   ├── CesUtils.java
│   │   ├── Dimension.java
│   │   ├── Push.java
│   │   ├── Query.java
│   │   ├── Trigger.java
│   │   └── package-info.java
│   ├── smn/
│   │   ├── AbstractSmn.java
│   │   ├── SmnConnectionInterface.java
│   │   ├── SmnUtils.java
│   │   ├── Publish.java
│   │   └── package-info.java
│   ├── dli/
│   │   ├── AbstractDli.java
│   │   ├── DliConnectionInterface.java
│   │   ├── DliService.java
│   │   ├── DliUtils.java
│   │   ├── Query.java
│   │   └── package-info.java
│   ├── eventgrid/
│   │   ├── AbstractEventGrid.java
│   │   ├── EventGridConnectionInterface.java
│   │   ├── EventGridUtils.java
│   │   ├── PutEvents.java
│   │   └── package-info.java
│   ├── dis/
│   │   ├── AbstractDis.java
│   │   ├── AbstractDisTrigger.java
│   │   ├── ConsumeOptionsInterface.java
│   │   ├── DisConnectionInterface.java
│   │   ├── DisService.java
│   │   ├── DisUtils.java
│   │   ├── DisWatermark.java
│   │   ├── SerdeType.java
│   │   ├── StartingPosition.java
│   │   ├── PutRecords.java
│   │   ├── Consume.java
│   │   ├── Trigger.java
│   │   ├── RealtimeTrigger.java
│   │   ├── package-info.java
│   │   └── models/
│   │       └── Record.java
│   ├── geminidb/
│   │   ├── AbstractGeminiDb.java
│   │   ├── PutItem.java
│   │   ├── GetItem.java
│   │   ├── DeleteItem.java
│   │   ├── Query.java
│   │   ├── Scan.java
│   │   └── package-info.java
│   ├── swr/
│   │   ├── AbstractSwr.java
│   │   ├── SwrConnectionInterface.java
│   │   ├── SwrUtils.java
│   │   ├── GetAuthToken.java
│   │   └── package-info.java
│   ├── iam/
│   │   ├── GetTemporaryCredentials.java
│   │   └── package-info.java
│   ├── mrs/
│   │   ├── AbstractMrs.java
│   │   ├── ClusterType.java
│   │   ├── CreateClusterAndSubmitJob.java
│   │   ├── DeleteCluster.java
│   │   ├── JobType.java
│   │   ├── LoginMode.java
│   │   ├── MrsConnectionInterface.java
│   │   ├── MrsService.java
│   │   ├── MrsUtils.java
│   │   ├── SafeMode.java
│   │   ├── SubmitJob.java
│   │   ├── package-info.java
│   │   └── models/
│   │       ├── JobConfig.java
│   │       └── NodeGroupConfig.java
│   ├── rfs/
│   │   ├── AbstractRfs.java
│   │   ├── RfsConnectionInterface.java
│   │   ├── RfsUtils.java
│   │   ├── RfsService.java
│   │   ├── Create.java
│   │   ├── Delete.java
│   │   └── package-info.java
│   └── obs/
│       ├── AbstractObs.java
│       ├── AbstractObsInterface.java
│       ├── AbstractObsObject.java
│       ├── AbstractObsTrigger.java
│       ├── ActionInterface.java
│       ├── AuthType.java
│       ├── ListInterface.java
│       ├── ObsService.java
│       ├── ObsUtils.java
│       ├── package-info.java
│       ├── models/
│       │   └── ObsObject.java
│       ├── Copy.java
│       ├── CreateBucket.java
│       ├── Delete.java
│       ├── DeleteBucket.java
│       ├── DeleteList.java
│       ├── Download.java
│       ├── Downloads.java
│       ├── List.java
│       ├── Trigger.java
│       └── Upload.java
├── src/test/java/io/kestra/plugin/huawei/
│   ├── ConnectionUtilsProxyTest.java
│   ├── SdkProxyTest.java
│   ├── TestProxy.java
│   ├── dataarts/
│   │   ├── DataArtsProxyTest.java
│   │   ├── DataArtsTasksTest.java
│   │   └── DataArtsUtilsTest.java
│   ├── dms/
│   │   ├── kafka/
│   │   │   ├── AbstractDmsKafkaTest.java
│   │   │   ├── ProduceConsumeTest.java
│   │   │   └── TriggerTest.java
│   │   └── rocketmq/
│   │       ├── AbstractDmsRocketMqTest.java
│   │       └── PublishConsumeTest.java
│   ├── functiongraph/
│   │   ├── FunctionGraphInvokeTest.java
│   │   └── FunctionGraphUtilsTest.java
│   ├── koocli/
│   │   └── KooCLITest.java
│   ├── ces/
│   │   ├── CesProxyTest.java
│   │   ├── CesUtilsTest.java
│   │   ├── QueryPushTest.java
│   │   └── TriggerTest.java
│   ├── smn/
│   │   ├── SmnUtilsTest.java
│   │   └── PublishTest.java
│   ├── dli/
│   │   ├── DliUtilsTest.java
│   │   └── QueryTest.java
│   ├── eventgrid/
│   │   ├── EventGridUtilsTest.java
│   │   └── PutEventsTest.java
│   ├── dis/
│   │   ├── DisUtilsTest.java
│   │   ├── DisServiceTest.java
│   │   ├── PutRecordsTest.java
│   │   ├── ConsumeTest.java
│   │   ├── TriggerTest.java
│   │   └── RealtimeTriggerTest.java
│   ├── geminidb/
│   │   ├── AbstractGeminiDbTest.java
│   │   ├── GeminiDbProxyTest.java
│   │   ├── GeminiDbValidationTest.java
│   │   ├── PutItemTest.java
│   │   ├── GetItemTest.java
│   │   ├── DeleteItemTest.java
│   │   ├── QueryTest.java
│   │   └── ScanTest.java
│   ├── swr/
│   │   ├── SwrUtilsTest.java
│   │   └── GetAuthTokenTest.java
│   ├── iam/
│   │   ├── ConnectionUtilsExchangeTest.java
│   │   ├── IamProxyTest.java
│   │   ├── TemporaryCredentialsConnectionTest.java
│   │   └── GetTemporaryCredentialsTest.java
│   ├── mrs/
│   │   ├── MrsUtilsTest.java
│   │   ├── CreateClusterAndSubmitJobTest.java
│   │   ├── SubmitJobTest.java
│   │   └── DeleteClusterTest.java
│   ├── rfs/
│   │   ├── RfsUtilsTest.java
│   │   ├── CreateTest.java
│   │   └── DeleteTest.java
│   └── obs/
│       ├── AbstractObsTest.java
│       ├── CopyTest.java
│       ├── CreateBucketTest.java
│       ├── DeleteBucketTest.java
│       ├── DeleteListTest.java
│       ├── DeleteTest.java
│       ├── DownloadTest.java
│       ├── DownloadsTest.java
│       ├── ListTest.java
│       ├── ObsProxyBodyTest.java
│       ├── ObsProxyTest.java
│       ├── ObsUtilsTest.java
│       ├── TriggerTest.java
│       └── UploadTest.java
├── build.gradle
├── docker-compose.yml
└── README.md
```

## Local rules

- Base the wording on the implemented packages and classes, not on template README text.
- OBS SDK: `com.huaweicloud:esdk-obs-java-bundle:3.25.5` (shaded, no BOM conflicts, slf4j excluded)
- `AuthTypeEnum.V2` is required for MinIO; real OBS uses `AuthTypeEnum.OBS` by default
- IAM SDK: `com.huaweicloud.sdk:huaweicloud-sdk-iam:3.1.152` (via `huaweicloud-sdk-bom` BOM); uses `GlobalCredentials` for AK/SK-based IAM calls and `IAMCredentials` (token in `X-Auth-Token` header) for the STS `createTemporaryAccessKeyByToken` call
- IAM tests use WireMock (`org.wiremock:wiremock-jetty12`) with `withEndpoint()` override to avoid network calls; production code uses `IamRegion.valueOf(region)` for endpoint resolution
- `TemporaryCredentialsConfig` uses field name `iamToken` (not `token`) to avoid clashing with the existing `securityToken` connection property; `GetTemporaryCredentials` keeps its public field named `token` for backward compatibility and maps it to `iamToken` when building the config
- ⚠️ **`ConnectionUtils.obtainTokenByPassword` (PASSWORD auth method) uses `IamClient.keystoneCreateUserTokenByPassword(...)`, not a hand-built HTTP call.** `/v3/auth/tokens` ignores the AK/SK signature the SDK client still attaches (it's the login call itself — no credential exists yet), but `AKSKSigner` rejects a blank ak/sk client-side, so the client is built with a well-formed placeholder `GlobalCredentials`. The response's `X-Subject-Token` is read via the typed `KeystoneCreateUserTokenByPasswordResponse#getXSubjectToken()`, not a response header lookup. On error, `ServiceResponseException#getErrorCode()`/`getErrorMsg()` are only populated when the response body is valid JSON matching a recognized shape — including IAM's Keystone-style nested `{"error":{"code":...,"message":...}}`, via the SDK's generic error extractor recursing into nested map values — **never** from a plain-text or unparseable body, which the SDK instead echoes verbatim into `errorMsg` with `errorCode` left `null`. `ConnectionUtils.describeIamError` gates on `errorCode != null` specifically to keep that raw, potentially sensitive echoed body out of the exception message. ⚠️ **For the same reason the `ServiceResponseException` must not be chained as the `IllegalStateException`'s cause when `errorCode == null`**: `ServiceResponseException#getMessage()` is set directly to that verbatim-echoed `errorMsg`, so attaching it as `cause` re-exposes the exact raw body `describeIamError` withheld, via `ex.getCause().getMessage()` (Kestra logs/renders full exception chains). `obtainTokenByPassword` therefore chains `e` only when `errorCode != null` and otherwise throws without a cause; `ConnectionUtilsExchangeTest#exchange_passwordAuth_403WithPlainBody_showsStatusWithoutRawBody` asserts `ex.getCause()` is null on the plain-body path to lock this in. The Keystone `title` field has no equivalent on `SdkErrorMessage` and is unrecoverable through this path
- ⚠️ **A non-2xx response with an unknown/chunked length and no `Content-Type` header crashes the IAM SDK's own OkHttp listener** (`DefaultHttpListener.postResponse`) with an opaque `SdkException("Failed to parse the Content-Type of ResponseBody")` — thrown before the SDK's own status-aware exception mapping ever runs, so the HTTP status code is lost entirely. Only triggers when `contentLength() != 0` (WireMock's default chunked transfer for a response with no explicit body reports `-1`, not `0`); a response that also omits any body avoids it only if `Content-Type` is present. Verified in `ConnectionUtilsExchangeTest#exchange_passwordAuth_401WithEmptyBody_stillShowsStatusHint`, whose stub sets `Content-Type: application/json` on an otherwise empty 401 specifically to route around this — matching real IAM/API-gateway error responses, which always set a Content-Type even for an empty body
- DMS Kafka uses `org.apache.kafka:kafka-clients:4.3.1` (standard Kafka wire protocol; no Huawei SDK)
- DMS RocketMQ uses `org.apache.rocketmq:rocketmq-client:5.5.0`; AK/SK passed via `AclClientRPCHook`; logback/slf4j excluded. The former standalone `rocketmq-acl` module (`AclClientRPCHook`, `SessionCredentials`) was folded into `rocketmq-client` from 5.4.0 onward and is no longer published separately, so no `rocketmq-acl` dependency is declared
- DMS Kafka integration test gate: `DMS_KAFKA_TESTS=true`; DMS RocketMQ gate: `DMS_ROCKETMQ_TESTS=true`
- DataArts: depends on `com.huaweicloud.sdk:huaweicloud-sdk-core` directly (version managed by `huaweicloud-sdk-bom`), not on the full `huaweicloud-sdk-dataartsstudio` module; only the core's `AKSKSigner` is used; the DLF job-lifecycle APIs are called via OkHttp (`DataArtsHttpClient`) with signed headers. `DataArtsStudioMeta` is therefore no longer on the classpath, so inspect route metadata with `javap` against the `dataartsstudio` jar fetched separately
- Shadow JAR size: `shadowJar` in `build.gradle` excludes natives for unsupported platforms (zstd-jni, snappy, lz4, netty), unused netty transports (quic, kqueue, io_uring, macOS DNS resolver) and, via `rocketmq-client` exclusions, `grpc-netty-shaded` and the OpenTelemetry exporters. Keep Linux x86_64 and aarch64 natives, plus the macOS aarch64 ones for zstd-jni and snappy (standalone Kestra on macOS): without them, consuming zstd/snappy Kafka records fails with `UnsatisfiedLinkError`. lz4 falls back to pure Java. Kafka clients and the AWS SDK cannot be dropped because the plugin classloader does not share them with core
- ⚠️ **DataArts Factory routes are `/v2/{project_id}/factory/...`, never `/v1/`.** The `/v1/{project_id}/jobs/...` paths the plugin originally used are not published on the API gateway: every method/path combination returns HTTP 404 `APIGW.0101` ("The API does not exist or has not been published in the environment"), verified against a live `dayu.tr-west-1.myhuaweicloud.com`. The v2 paths match the `HttpRequestDef` metadata embedded in the SDK's `DataArtsStudioMeta` (inspect with `javap -p -c` on the resolved jar), which declares no `/v1/` routes at all. A route that returns `APIGW.0301` ("Incorrect IAM authentication information") on an unauthenticated probe exists; `APIGW.0101` means it does not — use that to distinguish a wrong path from a permissions problem. Prefer the SDK metadata over the public API docs when *looking for* a route
- ⚠️ **But absence from `DataArtsStudioMeta` is NOT evidence that a route is unpublished** — the gateway serves routes the SDK metadata never declares. `GET /v2/{pid}/factory/jobs/{job_name}/instances/{instance_id}` (what `DataArtsService.getInstance` calls) appears nowhere in the metadata, yet answered **HTTP 200** with a real instance body — verified live on `ap-southeast-3`, job `job_6336`, instance `1479208`, 2026-07-29. So metadata absence is at most corroborating evidence, never proof, and a PR review finding resting on it alone is not yet a finding: only an authenticated live call settles whether a route exists. (This does **not** weaken the run-immediate / `jobs-stop` conclusions above — those rest on authenticated live probes returning `DLF.3051` and `APIGW.0101` respectively, with the metadata cited only as corroboration.) The `{instance_id}` segment is **honoured**, not ignored: instance `1` returns HTTP 400 `DLF.30137 "Job instance does not exist."`. ⚠️ Probing with the newest instance's own ID cannot establish that — an implementation that ignored the segment and returned the latest instance gives a byte-identical response, so always probe a **nonexistent** ID to separate the two
- ⚠️ **The by-ID response is a strict subset of `instances/detail`'s — five fields are absent.** Present: `instance_id`, `status`, `plan_time`, `start_time`. Absent: `job_instance_name`, `end_time`, `submit_time`, `execute_time`, `job_id` — `end_time` included, on an instance already reporting `status: success`. So `GetJobRun` with an `instanceId` emits five fewer populated outputs than the same task with it omitted; that is the route's behaviour, not a mapping bug like the camelCase one. `listInstancesFirstPage` is deliberately not used to backfill the gap: `instances/detail` exposes no `instance_id` filter, so matching one instance means paging until it appears — unbounded requests, and unreachable for an instance that has aged out of the list. ⚠️ A null field is *omitted* from Kestra outputs entirely, so `{{ outputs.x.jobInstanceName }}` on the by-ID path fails the referencing task with "Unable to find `jobInstanceName`" and hides every expression after it — dump `{{ outputs.x }}` as a map when probing an unknown response shape
- ⚠️ **No job-trigger route exists — `StartJobRun` uses `supplement-data`.** Both `POST /v2/{pid}/factory/jobs/{name}/run-immediate` and `POST .../jobs/{name}/start` reject every request with `DLF.3051 "The request parameter is invalid."`, verified live on `tr-west-1` (T-Systems EU sovereign) *and* `ap-southeast-3` (standard `.com`, Singapore), on run-once and periodically-scheduled jobs alike, with empty / `{"jobParams":[]}` / `{"jobParams":[],"useExecutionUser":false}` bodies and the `workspace` header present (omitting it → `APIGW.0106`, an APIGW-group rule across `/v2/{pid}/factory/*`). So this is **not** partition-specific — the earlier "expected to work on standard `.com` regions" guess was wrong. Corroborating: `DataArtsStudioMeta` declares **neither** route at any API version; the complete `factory/jobs` route set is `jobs`, `jobs/{job_name}/instances/detail`, `.../instances/retry`, `.../rename`, `.../tags`. GET `instances/detail` on the same family works (so signing/transport/workspace are correct), and the console's own Execute button uses the session-authed `/v1.0/{ws}/pipelines/run-pipelines` route, which 404s (`APIGW.0101`) on the public AK/SK gateway. **Do not re-probe run-immediate or `/start` body shapes on any region expecting a fix.** The pivot: `POST /v2/{pid}/factory/supplement-data` (SDK `CreateFactorySupplementDataInstance`) is declared in the metadata together with `GET .../supplement-data` and `POST .../supplement-data/{instance_name}/stop` — a complete create/poll/cancel triad, which is what `StartJobRun` and `StopJobRun` now use. ⚠️ Note an unauthenticated probe **cannot** tell a working route from a dead one here: run-immediate also answers `APIGW.0301` (gateway routes it) while failing `DLF.3051` once authenticated. Only an authenticated call settles it
- DataArts endpoint host is `dayu.<region>`, **not** `dataarts.<region>`: `DataArtsStudioRegion` maps all 26 of its regions to `https://dayu.<region>.myhuaweicloud.com`. `dataarts.<region>` resolves in most regions but has no DNS record in `tr-west-1`, so the old derivation failed outright there. `DataArtsUtils` has no `endpointSuffix` support (unlike CES/SMN/DLI), so non-`.com` partitions need an explicit `endpointOverride`
- ⚠️ **The only `start_date`/`end_date` form DataArts parses is `2026-07-28T00:00:00 +00`** — ISO date-time, `T` separator, then a **space**, then a whole-hour UTC offset (`±HH`, no minutes). This is documented only as an example in the API reference for [Creating a PatchData Instance](https://support.huaweicloud.com/intl/en-us/api-dataartsstudio/dataartsstudio_02_0199.html) (`2023-08-21T00:00:00 +08`); the SDK types both fields as bare `String` while the read side returns epoch millis, so nothing in the code or metadata reveals it. `StartJobRun.toWireDateTime` converts `yyyy-MM-dd` / `yyyy-MM-dd HH:mm:ss` / any ISO date-time (with or without a `Z`/`+HH:mm` offset, fractional seconds included) into it — date-only → `00:00:00` for start, `23:59:59` for end; offset-free → read as UTC; offset/zone-bearing → converted to UTC (never re-emitted with the original offset, since a non-whole-hour offset like `+05:30` has no representation in the documented `±HH` form and UTC is always exactly representable in it). A value already byte-for-byte in the exact wire form is passed through verbatim via a narrow regex — not a generic "looks like it has an offset" check, which used to forward conventional ISO spellings (`...Z`, `...+02:00`) unconverted and let them reach the API unparsed. ⚠️ **An unparsed value is reported as `DLF.30121`, not as a format error**: both ends collapse to the same instant, so the API answers "The end time should be at least 2 second later than the start time" regardless of the range requested. Verified live on `ap-southeast-3` — `yyyy-MM-dd`, `yyyy-MM-dd HH:mm:ss` *and* epoch millis all yield `DLF.30121`, the last two even for a full-day range. Two earlier conclusions from that error were therefore wrong and are corrected here: the range width was never the problem, and "`yyyy-MM-dd` parses fine because it got as far as comparing them" was backwards. Do not diagnose `DLF.30121` by widening the range — check the wire values in the INFO log line first
- ⚠️ **Supplement-data requires the target job to have a trigger.** `POST .../factory/supplement-data` rejects a run-once / manually-triggered job with `DLF.30111 "The job [<name>] should be cron job or http trigger or parent trigger."` — verified live on `ap-southeast-3` against `job_1354`. The job needs a cron schedule, an HTTP trigger, or a parent job; the schedule does **not** have to fire for supplement-data to work, it only has to exist. Combined with the absence of any working trigger route, this means **a manual/run-once DataArts job cannot be driven from Kestra at all** — adding a schedule in the console is a prerequisite. `DataArtsService.createSupplementData` maps this code to a hint saying so. Reaching `DLF.30111` is itself a useful signal: it is a DLF *domain* error, so signing, routing, headers and body shape all passed — but **not** the date format, which is validated later (the run that cleared `DLF.30111` then failed `DLF.30121` on unparsed dates)
- ⚠️ **`AKSKSigner` does not reliably echo `Content-Type` back in its header map**, even though `HttpRequest.Builder#withContentType` feeds it into the canonical request. When it doesn't, nothing sets the header on the outgoing JDK request and the API gateway rejects the call before DLF ever sees it: `APIGW.0106 "Invalid header parameter: Content-Type, required"` on `POST /v2/{pid}/factory/supplement-data` (GET routes are unaffected — the gateway only declares it required on POST). `DataArtsService.invoke` therefore adds `Content-Type: application/json` **only when absent** from the signed-header map, matched case-insensitively: setting it unconditionally yields a duplicate that arrives comma-joined as `application/json, application/json` and breaks signature verification. ⚠️ A WireMock `withHeader("Content-Type", not(containing(",")))` assertion **passes when the header is absent entirely**, which is how the missing header shipped despite a test that looked like it covered it — pair every negative header matcher with a positive `equalTo`
- ⚠️ **Supplement-data statuses are UPPER CASE (`SUCCESS`/`RUNNING`/`CANCEL`) — a different vocabulary from the lower-case job-instance statuses.** Documented on [Querying PatchData Instances](https://support.huaweicloud.com/intl/en-us/api-dataartsstudio/dataartsstudio_02_0192.html) as the values the `status` filter accepts, and the response example returns `"RUNNING"`. `isSupplementDataTerminalState` originally guessed the lower-case set, so a finished run was never recognised as terminal and polled until `maxDuration`. It now matches case-insensitively over `SUCCESS`/`FAIL`/`FAILED`/`CANCEL`/`CANCELED`/`CANCELLED`/`STOP`/`STOPPED` (only `SUCCESS` = success) and still treats an unrecognised value as **non-terminal**, so the worst case is a timeout rather than a wrong outcome. `isTerminalState` (job instances, lower-case `success`/`fail`/`skip`) and `isSupplementDataTerminalState` must never be used on each other's values. Only `FAIL`/`FAILED`/`STOP`/`STOPPED` remain unverified — the doc lists just the three filterable values
- ⚠️ **A supplement-data run fans out to one job instance per scheduled slot in the date range, executed serially at `parallel: 1` — so `RUNNING` for minutes is normal, not a stall.** Verified live on `ap-southeast-3`: `job_8139` (hourly schedule) over the default single-day range produced hourly `P_job_8139_<timestamp>` instances, each finishing in seconds but starting ~10 s apart, all `Successful` — visible in the console's **Monitor Instance** view (Job Monitoring), *not* under Supplement Data, which lists only the parent run. A `maxDuration` of `PT2M` timed out on it; size `maxDuration` for `slots × per-instance time`, or narrow the range to a single scheduling period to trigger exactly one instance. ⚠️ Console timestamps render in the account timezone (GMT+2 in this account) while the plugin logs UTC — convert before concluding that instances belong to a different run
- ⚠️ **`supplement_data_run_time` is omitted by default and that is correct.** The doc's stated default of `time_of_day: "00:00-00:00"` reads like a zero-width execution window, and it was briefly assumed to be why a run sat in `RUNNING`; the console then showed that same run had executed every instance immediately. So the default does **not** restrict execution — the timeout was `maxDuration` being too short for a 24-instance serial backfill (see above). The `runTimeWindow` property exists to confine a backfill to off-peak hours (`01:00-05:00`), nothing more. Do not make it default to a full-day window "to be safe": that would silently constrain runs based on a disproven inference
- ⚠️ **`page` on `GET .../factory/supplement-data` is 0-based** ("default 0, must be ≥ 0"), unlike the 1-based `offset` in MRS's `ShowJobExeListNew`. `getSupplementData` sent `page=1` — the *second* page — which for a name-filtered query returns an empty `rows` array, indistinguishable from "no such run". Symptom: `StartJobRun` created the run successfully (HTTP 200) and then failed with "was accepted but never appeared in the run list" after polling out the full `maxDuration`, pointing suspicion at creation rather than at the query. The WireMock GET stub now pins `withQueryParam("page", equalTo("0"))` so a regression fails the suite instead of only showing up live, and a miss logs the returned `total` plus the row names at DEBUG to make "wrong query" distinguishable from "not there yet"
- ⚠️ **The only published stop route is for supplement-data, not job instances.** `POST /v2/{pid}/factory/supplement-data/{instance_name}/stop` exists (SDK `StopFactorySupplementDataInstance`) and is what `StopJobRun` calls. There is still **no** stop route for a plain job instance: all of `POST|PUT /v2/{pid}/factory/jobs/{job}/instances/{id}/stop`, `POST .../jobs/{job}/stop`, `POST .../jobs/{job}/instances/stop` and `POST .../jobs/instances/{id}/stop` return `APIGW.0101`, and `DataArtsStudioMeta` declares none. Consequence: a run triggered from the console cannot be stopped from Kestra — `StopJobRun` only works on runs `StartJobRun` created
- DataArts reports every timestamp as 13-digit epoch millis. `JobRun`/`SupplementDataRun` and all three task outputs convert them to `Instant` at the mapping boundary (`instantOrNull`), so outputs render ISO-8601 rather than `endTime: 1785227336000` — matching the `Instant` convention in `plugin-gcp` and this plugin's own `swr.GetAuthToken#expiry`. ⚠️ `execute_time` is the exception: it is an elapsed **duration**, not a timestamp, despite sitting alongside `plan_time`/`start_time`/`end_time` — a live instance returned `execute_time: 4000` with `end_time - start_time == 4000`. It maps to `Duration` (`PT4S`); test fixtures must keep it consistent with `end_time - start_time` or they encode a 53-year runtime
- ⚠️ **Factory instance JSON is `snake_case` on the wire — `instance_id`, not `instanceId`.** `nodeToJobRun` originally read camelCase keys, so every field except `status` (spelled identically in both conventions) mapped to `null`: `GetJobRun` emitted a two-field output (`jobName` echoed from input + `status`), and `StartJobRun.resolveNewestInstance` could never satisfy its `instanceId > waterMark` filter, so it would have timed out even if `run-immediate` worked. Found by QA on ap-southeast-3, not by the unit tests — the WireMock fixtures stubbed camelCase too, mirroring the bug. Authoritative field names come from the `@JsonProperty` annotations on the SDK's `JobInstance` model (`javap -v`): `instance_id`, `job_instance_name`, `status`, `plan_time`, `start_time`, `end_time`, `execute_time`, `submit_time`, `job_id`, `instance_type`, `version`, `force_success`, `ignore_success`. **There is no `last_update_time` and no `error_message`** — the `lastUpdateTime`/`errorMessage` outputs those tasks used to expose could never be populated and were removed. Keep test fixtures in snake_case so they can catch this class of bug
- ⚠️ **The job-run instance ID is a `Long` and is not visible anywhere in the console.** `JobInstance.instance_id` is numeric; the `instanceId=<uuid>` query parameter in DataArts console URLs is the **DataArts Studio service instance** (SDK `InstanceDetailDTO.id`, a `String` UUID with VPC/flavor/nodes), a completely unrelated entity. The Job Monitoring grid exposes only `job_instance_name`, not the numeric ID, and it has no column for it. So the only way to obtain a valid `instanceId` is `GetJobRun` with `instanceId` omitted (resolves the latest run) — **not** `StartJobRun`'s output, which since the supplement-data rework identifies its run by `runName` and returns no instance ID at all (its `Output` has no such field, so `{{ outputs.<start>.instanceId }}` renders empty). Passing the console UUID yields a bare `JsonParseException: Unrecognized token` from Kestra's property coercion, with no mention of the property or expected type
- ⚠️ **The instance status enum is `waiting`/`running`/`success`/`fail`/`manual`/`pause`/`skip`/`freeze`** (SDK `JobInstance$StatusEnum`) — nothing else. `isTerminalState`/`isSuccessState` previously matched invented values: `forceSuccess`/`ignoreSuccess` are separate **boolean** fields on the instance and never appear as a status (dead branches), and `skip-by-depend`/`running-exception`/`manual-stop` are not in the enum at all. The real terminal set is `success`/`fail`/`skip`; treating `skip` as non-terminal made a skipped instance poll until `maxDuration`. `manual`/`pause`/`freeze` await an operator and are intentionally non-terminal
- ⚠️ **Manual `AKSKSigner` signing does not handle temporary credentials for you.** `AKSKSigner.sign(request, credentials)` reads only `ak`/`sk` and ignores `BasicCredentials#withSecurityToken` entirely — the SDK injects `X-Security-Token` in `BasicCredentials#syncProcessAuthRequest`, which the manual signing path in `DataArtsService.invoke` never calls. Symptom of getting this wrong: STS credentials fail with `APIGW.0301 / ak <ak> not exist`, indistinguishable from a bad key. The header must be added to the SDK `HttpRequest` **before** signing (verified: `SignedHeaders` then becomes `host;x-sdk-date;x-security-token`) **and** copied onto the outgoing JDK request, because the map returned by `sign()` holds only `Authorization`/`Host`/`X-Sdk-Date` — signing it without sending it yields a signature mismatch. Only DataArts signs by hand; every other service goes through an SDK client and gets this for free
- DataArts Studio integration test gate: `DATAARTS_TESTS=true`; WireMock-based unit tests run unconditionally. ⚠️ The WireMock tests stub whatever paths the code sends, so they **cannot** catch a wrong route — they stayed green for the entire life of the dead `/v1/` paths. `DataArtsTasksTest` now builds every path through the `startPath`/`instancesDetailPath`/`instancePath` helpers, which must mirror the real published routes; changing a route means changing the helper, not the individual stubs
- ⚠️ **A caller-chosen `runName`/`jobName` reaching the wire pre-encoded (via a bare `URLEncoder.encode` call) double-encodes for any value `URLEncoder` actually transforms — a space, or a non-ASCII character.** `AKSKSigner` re-encodes every query value and path segment itself (`SignUtils#urlEncode`) when it builds the canonical request it signs, from the *raw* value passed to `addQueryParam`/`.withPath(...)`. Pre-encoding before that point means the signer encodes an already-encoded string a second time, while `DataArtsService.invoke`'s own wire-URL construction stayed single-encoded — an opaque `APIGW.0301` signature mismatch, verified only against the fixed-value WireMock fixtures (`kestra_test_run_0001`, `my_etl_job`), which are alnum/underscore and so never touched by `URLEncoder` — meaning every unit test stayed green regardless. `DataArtsService.invoke` now takes RAW path/query values, forwards them raw to the SDK for signing, and separately builds the wire URL via `encodeUriComponent` (`URLEncoder` normalised to proper RFC 3986 form — space → `%20`, not `URLEncoder`'s `+`, which is doubly wrong inside a path segment) — the *only* place either gets encoded, matching the SDK's own single encoding pass on the signing side
- `parallel` on `StartJobRun` is bounded **1–5**, quoting the [Creating a PatchData Instance](https://support.huaweicloud.com/intl/en-us/api-dataartsstudio/dataartsstudio_02_0199.html) parameter table ("The value ranges from 1 to 5"), which also marks the field **mandatory** — hence it is always sent, never omitted at its default. Enforced at render time in `renderedParallel(...)` because `@Min`/`@Max` cannot apply to a `Property<>` (no Hibernate ValueExtractor — same reason `geminidb` validates `limit` in `renderedLimit()`). Client-side enforcement matters here because an out-of-range value comes back as `DLF.3051 "The request parameter is invalid."`, which `createSupplementData`'s hint attributes to the job name or the date format — the two causes that actually produce it in practice — and so would point at the wrong property entirely. ⚠️ That same doc page lists two body params the plugin never sends, `priority` and `reverse_order` (0 ascending / 1 descending); neither is required, but `reverse_order` is the documented way to backfill newest-period-first should anyone ask for it
- `StartJobRun` overrides `kill()`: a killed Kestra execution otherwise leaves the supplement-data run (and every DLF instance it still has queued — up to `parallel: 1`, one per scheduling period in the range) executing/billing in Huawei Cloud with nothing to stop it. Follows the standard `AtomicReference<Runnable> killable` + `AtomicBoolean isKilled` pattern (see `dli.Query#kill()`); `killable` is set right after `createSupplementData` succeeds (the run name is known before that, but nothing exists remotely to cancel yet) and calls `DataArtsService.stopSupplementData` best-effort, catching and logging rather than throwing
- FunctionGraph SDK: `com.huaweicloud.sdk:huaweicloud-sdk-functiongraph` (version managed by `huaweicloud-sdk-bom`); uses `FunctionGraphClient` from the SDK; `FunctionGraphRegion.valueOf(region)` for known regions with fallback to `withEndpoint` for unknown ones
- FunctionGraph integration test gate: `FUNCTIONGRAPH_TESTS=true`; WireMock-based unit tests run unconditionally
- KooCLI uses `io.kestra:script` (already a compile dependency); no new SDK; default image `ubuntu:26.04` (glibc required, Alpine/musl unsupported). AK/SK, region, and security token are injected as env vars (`HUAWEICLOUD_SDK_AK`/`SK`/`REGION`/`SECURITY_TOKEN`); KooCLI reads none of them from the environment (only CLI flags or a saved profile), so a guarded `hcloud configure set --cli-profile=default` step writes a `default` profile referencing those env vars by shell name (e.g. `--cli-region="$HUAWEICLOUD_SDK_REGION"`) so secret values expand only inside the container, never on argv or in logs. No global output-format param; use `--cli-output=json|table|tsv` per command. Two guarded bootstrap steps prepend the user commands and auto-skip on prebuilt images: (1) `command -v curl || apt-get install ... curl ca-certificates tar`; (2) `command -v hcloud || curl ... | bash -s -- -y`. Each `hcloud` binary is partition-specific: it validates `--cli-region` against a baked-in catalog with no runtime override (not even `--cli-endpoint`), so the install URL is chosen by a 3-tier `resolveInstallScriptUrl(...)`: (1) explicit `installScriptUrl` (`Property<String>`, `null` by default) wins, for HCS/dedicated/future partitions; (2) a known sovereign region in `SOVEREIGN_INSTALL_URLS` (currently `eu-west-101`, its own `myhuaweicloud.eu` binary); (3) otherwise `INTERNATIONAL_INSTALL_URL` (`myhuaweicloud.com`), covering the full standard region catalog plus `eu-west-0`. Standard and EU-sovereign regions are both zero-config; `installScriptUrl` is only for HCS/dedicated/future partitions. `projectId`/`domainId` (inherited from `AbstractConnection`) are not used by KooCLI (documented as no-ops; no verified stable `configure set` flag for them). Integration test gate: `HUAWEI_CLI_TESTS=true`; unit tests run unconditionally
- CES SDK: `com.huaweicloud.sdk:huaweicloud-sdk-ces` (version managed by `huaweicloud-sdk-bom`); uses `CesClient` (v1) from the SDK; `CesRegion.valueOf(region)` for known regions with fallback to `withEndpoint` for unknown ones
- CES `showMetricData` requires at least one dimension (`dim.0` is `NON_NULL_NON_EMPTY` at the SDK level); `Query`/`Trigger` enforce 1–3 dimensions accordingly. `createMetricData` (`Push`) does not enforce this, so dimensions stay optional per metric there
- CES v1 APIs embed the project ID in the request path (`/V1.0/{project_id}/...`). The SDK auto-discovers the project only when resolving the endpoint from its region enum; a custom endpoint (`endpointOverride` or `endpointSuffix`, e.g. sovereign clouds like `myhuaweicloud.eu`) bypasses that and leaves `{project_id}` unsubstituted, yielding an opaque gateway 400 (`ces.0047 "URI incorrect."` / APIGW auth errors). `AbstractCes.client()` therefore fails fast requiring `projectId` whenever a custom endpoint is set — applies to `Push`, `Query`, and `Trigger` (which runs through `Query`)
- CES `Push` always sends `ttl` (default 172800s / 2 days) and `collect_time` (default now); CES marks both mandatory on `createMetricData`, so they are never omitted even when the flow leaves them unset
- CES integration test gate: `CES_TESTS=true`; WireMock-based unit tests run unconditionally
- SMN SDK: `com.huaweicloud.sdk:huaweicloud-sdk-smn` (version managed by `huaweicloud-sdk-bom`); the publish API lives in `com.huaweicloud.sdk.smn.v2` (`SmnClient.publishMessage`); `SmnRegion.valueOf(region)` for known regions with fallback to `withEndpoint` for unknown ones, using the CES-style suffix-first ordering so an explicit `endpointSuffix` always wins for sovereign clouds
- SMN v2 APIs embed the project ID in the request path (`/v2/{project_id}/notifications/topics/{topic_urn}/publish`), same failure mode as CES: a custom endpoint (`endpointOverride`/`endpointSuffix`) bypasses the SDK's automatic project discovery, so `AbstractSmn.client()` fails fast requiring `projectId` whenever a custom endpoint is set
- SMN topics are addressed by URN (`urn:smn:<region>:<project_id>:<topic_name>`), not an ARN; `Publish` sends exactly one message per call (no AWS-style multi-message `from` batching)
- `Publish` requires exactly one of `message`, `messageStructure`, or `messageTemplateName` — fails fast naming all three when zero or more than one is set. `tags` is only valid together with `messageTemplateName`
- SMN's `MessageAttribute.TypeEnum` also defines `STRING_ARRAY` and `PROTOCOL`, but `Publish.MessageAttributeType` only exposes `STRING` — the common case; extending to array/protocol semantics is deferred until a concrete need arises
- SMN integration test gate: `SMN_TESTS=true` (real SMN topic; requires `SMN_TOPIC_URN` and `SMN_REGION` env vars); WireMock-based unit tests run unconditionally
- DLI SDK: `com.huaweicloud.sdk:huaweicloud-sdk-dli` (version managed by `huaweicloud-sdk-bom`); the SQL-job API lives in `com.huaweicloud.sdk.dli.v1` (not `v3`, despite DLI's own API docs calling it a "v3-generation" client); `DliRegion.valueOf(region)` for known regions with fallback to `withEndpoint` for unknown ones, using the CES-style suffix-first ordering (not FunctionGraph's enum-first ordering) so an explicit `endpointSuffix` always wins for sovereign clouds
- DLI v1 APIs embed the project ID in the request path (`/v1.0/{project_id}/...`), same failure mode as CES: a custom endpoint (`endpointOverride`/`endpointSuffix`) bypasses the SDK's automatic project discovery, so `AbstractDli.client()` fails fast requiring `projectId` whenever a custom endpoint is set
- DLI `Query`'s `STORE` fetch type opens a second SDK client (`ObsClient`, via `ObsService.buildClient(...)`) against a different host than the DLI endpoint; it inherits AK/SK/region/`endpointSuffix` from the same connection config but never reuses the DLI `endpointOverride` — dedicated `obsEndpointOverride`/`obsPathStyleAccess`/`obsAuthType` properties target the OBS read-back explicitly
- DLI's `previewSqlJobResult` (used by `fetchType=FETCH`/`FETCH_ONE`) is hard-capped at 1000 rows and does not paginate; `STORE` (export-result job to OBS, then read back) is the only way to retrieve a full result set
- DLI `Query` overrides `kill()` to call `cancelSqlJob` on whichever job (query or export) is currently in flight, so a killed execution doesn't leave a DLI queue job running/billing in the background
- DLI integration test gate: `DLI_TESTS=true` (real DLI + OBS, or MinIO for the OBS read-back leg via `obsEndpointOverride`/`obsPathStyleAccess=true`/`obsAuthType=V2`); WireMock-based unit tests run unconditionally
- DLI's shared `default` queue rejects `previewSqlJobResult` outright (`Do not support use default queue to getJobResult`) — a permanent Huawei DLI limitation, confirmed against a live account. `Query` therefore fails fast with `IllegalArgumentException` before submitting the job when `fetchType` is `FETCH`/`FETCH_ONE` and the resolved queue is the `default` queue (an omitted `queue` also resolves to `default`). `STORE` (export-result to OBS) and `NONE` both work on the `default` queue and are unaffected
- EventGrid SDK: `com.huaweicloud.sdk:huaweicloud-sdk-eg` (version managed by `huaweicloud-sdk-bom`); the `putEvents` API lives in `com.huaweicloud.sdk.eg.v1` (`EgClient`, `com.huaweicloud.sdk.eg.v1.model`); `EgRegion.valueOf(region)` for known regions with fallback to `withEndpoint` for unknown ones, using the CES-style suffix-first ordering so an explicit `endpointSuffix` always wins for sovereign clouds
- EventGrid v1 APIs embed the project ID in the request path (`/v1/{project_id}/...`), same failure mode as CES: a custom endpoint (`endpointOverride`/`endpointSuffix`) bypasses the SDK's automatic project discovery, so `AbstractEventGrid.client()` fails fast requiring `projectId` whenever a custom endpoint is set
- ⚠️ EventGrid's EU/sovereign host is unverified: the SDK's `EgRegion` enum has no EU entry (so an unknown region always falls back to suffix-derivation, `eg.<region>.myhuaweicloud.com`), while Huawei's own EU documentation shows a different host (`events.eu-west-101.myhuaweicloud.eu`). Use `endpointOverride`/`endpointSuffix` as the escape hatch until this is verified against a live EU-sovereign account
- `PutEvents` has no per-request batch cap enforced client-side — EventGrid's documented limit (if any) is unknown, so the task always sends the full `events` list in a single `putEvents` call and surfaces any size-related API error verbatim rather than guessing a safe chunk size
- EventGrid integration test gate: `EVENTGRID_TESTS=true`; WireMock-based unit tests run unconditionally
- DIS SDK: `com.huaweicloud.sdk:huaweicloud-sdk-dis` (version managed by `huaweicloud-sdk-bom`); the stream API lives in `com.huaweicloud.sdk.dis.v2` (`DisClient`); `DisRegion.valueOf(region)` for known regions with fallback to `withEndpoint` for unknown ones, using the CES-style suffix-first ordering so an explicit `endpointSuffix` always wins for sovereign clouds
- DIS v2 APIs embed the project ID in the request path (`/v2/{project_id}/...`), same failure mode as CES/SMN/DLI: a custom endpoint (`endpointOverride`/`endpointSuffix`) bypasses the SDK's automatic project discovery, so `AbstractDis.client()`/`AbstractDisTrigger.client()` (both delegating to `DisService.buildClient(...)`) fail fast requiring `projectId` whenever a custom endpoint is set
- ⚠️ **The `projectId` fail-fast must key off the *resolved* endpoint, not the input properties.** `requireProjectIdForCustomEndpoint(rOverride, rSuffix, projectId)` derives "is this a custom endpoint?" from `endpointOverride`/`endpointSuffix` alone — but `DisService.buildClient` also lands on `withEndpoint(...)` from the `DisRegion.valueOf` **catch block** when a region is missing from the SDK enum, with neither property set. That path bypasses project auto-discovery identically while sailing past the guard, yielding an opaque gateway 400 with `{project_id}` unsubstituted instead of the actionable message. Fixed by a second guard, `requireProjectIdForRegionNotInSdkEnum(region, projectId)`, called from that catch block; `DisServiceTest` pins it (verified to fail when the call is removed). ⚠️ **Do not add a `regionInSdkEnum_withoutProjectId` test that builds a client** — for an enum-known region with no `projectId` the SDK performs project auto-discovery *while building*, i.e. a live IAM call, which fails `APIGW.0301` in CI. The silent-guard case is covered offline at the `DisUtils` level instead. The same latent gap likely exists in CES/SMN/DLI/EventGrid/MRS, which all copy the 3-arg guard — check before trusting it there
- DIS has no dedicated `putRecords`/`getRecords`/`getPartitionCursor` methods on `DisClient` despite the model classes (`PutRecordsRequest`, etc.) being named that way: writes go through `sendRecords` (wrapping `PutRecordsRequest`/`PutRecordsResultEntry`), partition-cursor resolution through `showCursor` (`ShowCursorRequest.CursorTypeEnum`: `TRIM_HORIZON`/`LATEST`/`AT_TIMESTAMP`/`AT_SEQUENCE_NUMBER`/`AFTER_SEQUENCE_NUMBER`), reads through `consumeRecords`, and partition enumeration through `showStream` (paginated via `hasMorePartitions`/`startPartitionId`)
- `PutRecords` can receive an HTTP 200 from `sendRecords` while still rejecting individual records (`failedRecordCount` > 0 in the body) — `failOnUnsuccessfulRecords` (default `true`) fails the task in that case; per-record results (including `errorCode`/`errorMessage`) are written to ION at `uri` rather than returned inline, since a batch can be arbitrarily large
- `Trigger` and `RealtimeTrigger` deliberately avoid DIS's server-side app/checkpoint API (`CreateApp`/`CommitCheckpoint`/`ShowCheckpoint`/`ShowConsumerState`) in favor of client-side partition cursors plus a watermark (last delivered sequence number per partition) persisted in the flow's namespace KV Store, mirroring `ces.Trigger`'s watermark approach; the KV key is length-prefixed (`dis_trigger_watermark_<flowId.length()>_<flowId>_<triggerId>`) to avoid `flowId`/`triggerId` concatenation collisions
- DIS integration test gate: `DIS_TESTS=true` (real DIS stream; requires `DIS_STREAM_NAME` and `DIS_REGION` env vars); WireMock-based unit tests run unconditionally
- MRS SDK: `com.huaweicloud.sdk:huaweicloud-sdk-mrs` (version managed by `huaweicloud-sdk-bom`); MRS V2 (`com.huaweicloud.sdk.mrs.v2.MrsClient`) is the vendor-recommended API for cluster+job creation (`createCluster` for cluster-only, `runJobFlow` for cluster+steps in one request — `runJobFlow` rejects an empty `steps` field, so `CreateClusterAndSubmitJob` routes by whether `steps` is set) and job submission/status/cancellation (`createExecuteJob`/`showSingleJobExe`/`stopJob`/`showJobExeListNew`), but has **no cluster-detail or delete-cluster endpoint** — those only exist on the older V1 API (`com.huaweicloud.sdk.mrs.v1.MrsClient`, `showClusterDetails`/`deleteCluster`). `AbstractMrs` therefore builds both client versions from a shared generic `buildClient` helper; both resolve to the identical host (`mrs.<region>.myhuaweicloud.com`)
- MRS APIs embed the project ID in the request path (e.g. `/v2/{project_id}/run-job-flow`, `/v2/{project_id}/clusters`, `/v1.1/{project_id}/clusters/{cluster_id}`), same failure mode as CES/DLI/SMN/EventGrid: a custom endpoint (`endpointOverride`/`endpointSuffix`) bypasses the SDK's automatic project discovery, so `AbstractMrs`'s client builders fail fast requiring `projectId` whenever a custom endpoint is set
- MRS's V1 `Cluster` response model uses **camelCase** JSON keys (`clusterId`, `clusterState`, …) — unlike every V2 model in the same SDK jar, which uses snake_case (`cluster_id`, `job_state`, …). Confirmed by inspecting the SDK's embedded `HttpRequestDef`/`@JsonProperty` metadata directly; get this wrong in a WireMock stub and the test silently gets an all-null `Cluster` back instead of a deserialization error
- ⚠️ `ClusterType`/`LoginMode`/`SafeMode`/`JobType` enum wire values (`ANALYSIS`/`STREAMING`/`MIXED`/`CUSTOM`, `PASSWORD`/`PUBLICKEY`, `SIMPLE`/`KERBEROS`, `MapReduce`/`SparkSubmit`/`HiveScript`/`HiveSql`/`DistCp`/`SparkScript`/`SparkSql`/`Flink`) are based on Huawei's public MRS V2 API documentation, not verified against a live cluster creation — same caveat as the EventGrid EU endpoint above. Use `endpointOverride` against a WireMock/real endpoint to confirm before relying on an unusual combination in production
- `CreateClusterAndSubmitJob`'s response (`createCluster` or `runJobFlow`) only returns the new `clusterId` — no job IDs for any submitted `steps`. When `wait=true`, job IDs are resolved best-effort afterward via `showJobExeListNew` (paginated: `offset` is a 1-based page index, `limit` the page size — live-verified in eu-west-101, where `offset=0` is rejected with `MRS.0002`; the `submitted_time_begin` watermark is epoch millis), matching by job name; because MRS registers the steps in the job-executions list ~50s *after* the cluster reaches `running`, `resolveStepJobIds` **polls** (up to `JOB_ID_RESOLUTION_TIMEOUT`, 5 min) until every step resolves rather than doing a single immediate lookup. When `wait=false`, `jobIds` is always empty since the cluster and its steps are still being provisioned asynchronously
- `CreateClusterAndSubmitJob` does not override `kill()`: the cluster it creates is a long-lived infrastructure resource, not an ephemeral job owned by the task, so a killed Kestra execution does not delete it (mirrors the reasoning that keeps `DeleteCluster` a separate, explicit task). `SubmitJob` does override `kill()` (via `stopJob`) since the job execution it submits is a Kestra-owned cancellable unit of work
- MRS billing is hardcoded to pay-per-use (`ChargeInfo.chargeMode=postPaid`) in `CreateClusterAndSubmitJob` — prepaid clusters are out of scope, since job-triggered clusters are on-demand by nature
- MRS integration test gate: `MRS_TESTS=true` (real MRS; requires `MRS_REGION`, a pre-existing running cluster via `MRS_TEST_CLUSTER_ID`, plus the shared `HUAWEI_ACCESS_KEY`/`HUAWEI_SECRET_ACCESS_KEY`/`HUAWEI_PROJECT_ID`) — only exercises `SubmitJob` against that pre-existing cluster, since cluster creation/deletion is too slow and costly to run on every gated CI pass; WireMock-based unit tests (covering all three tasks) run unconditionally
- GeminiDB for NoSQL ships a DynamoDB-Compatible API (wire-compatible with Amazon DynamoDB over HTTPS with SigV4 AK/SK signing — Huawei's own docs connect via boto3 with an explicit `endpoint_url`), so the plugin uses the **AWS SDK v2** (`software.amazon.awssdk:dynamodb` + `apache-client` for the sync HTTP transport, pinned explicitly in `AbstractGeminiDb`) as the wire-compatible client, not any Huawei-branded SDK. The `huaweicloud-sdk-nosql` SDK is control-plane only (instance CRUD) and has no item-level data-plane API, so it is not used at all
- Both `software.amazon.awssdk:dynamodb` and `apache-client` are declared **without an explicit version**: the `io.kestra:platform` BOM (already `enforcedPlatform`'d in this project) imports `software.amazon.awssdk:bom`, so the AWS SDK version is aligned automatically — same mechanism `plugin-aws` relies on
- ⚠️ **`proxy` (authenticated HTTP proxy) — transport matrix.** The core `ProxyConfiguration` is declared on `AbstractConnectionInterface` (`@PluginProperty(group = "connection")`), carried to every client through `HuaweiClientConfig#proxy` (a redacting `ConnectionUtils.HuaweiProxy`, built by `ConnectionUtils.resolveProxy`), and rejected up front unless `address` is blank (no proxy) or a bare host/IP — any `address` containing `@` or `/` (scheme, `user:pass@`, path) is refused with a message that never echoes the raw value, since it may carry a password — plus `type: HTTP` with a `port` and both-or-neither `username`/`password`. Resolution rules mirror plugin-box, except half-set credentials are rejected rather than silently sent unauthenticated. An explicit `proxy` always wins and there is no non-proxy hosts list. Per transport:
  - **Huawei SDK clients** (CES/SMN/DLI/EG/DIS/MRS V1+V2/RFS/SWR/FunctionGraph, and every `IamClient`): `.withHttpConfig(ConnectionUtils.httpConfig(proxy))`. The IAM exchange, `GetTemporaryCredentials` and the SDK's project auto-discovery (it reuses the calling client's `HttpConfig`) are therefore proxied. ⚠️ The SDK core's proxy authenticator (`DefaultHttpClient`) only answers the **preemptive** `OkHttp-Preemptive` challenge, which OkHttp issues on an HTTPS `CONNECT`; for any real `407` it returns `null`. Consequence: every real (HTTPS) Huawei endpoint works, but an `http://` `endpointOverride` behind a proxy that requires authentication fails with HTTP 407 for these services. Wrong proxy credentials surface as `DefaultHttpClient ConnectionException` caused by `java.io.IOException: Failed to authenticate with proxy` — the services' own error wrappers do not name the proxy
  - **OBS**: `ObsConfiguration#setHttpProxy(host, port, user, password)` in `ObsService.buildClient` (shared by `AbstractObs`, `AbstractObsTrigger` and DLI `Query`'s `STORE` read-back); the OBS SDK sends proxy credentials only after a real `407` on plain `http://` (preemptive only on an HTTPS `CONNECT`), so a request must be replayable: `Upload` stages the internal-storage file to a temp file (deleted in a `finally`) and sends a `FileInputStream`, which the SDK rewinds via its channel, **only when a proxy is configured** — without one it streams straight from internal storage — any other stream is replayable only up to `httpclient.write-buffer-size`, otherwise `ObsException: UnRepeatable` (regression: `ObsProxyBodyTest`/`ObsProxyTest`). `Copy` (headers only) and `DeleteList` (byte-array XML body) were verified replayable
  - **GeminiDB**: `AbstractGeminiDb.client()` always pins `ApacheHttpClient` with `software.amazon.awssdk.http.apache.ProxyConfiguration` (`useSystemPropertyValues(false)`/`useEnvironmentVariableValues(false)`, so only the explicit property applies). `url-connection-client` was removed: it sends `Proxy-Authorization` as a request header and `HttpURLConnection` never puts it on the HTTPS `CONNECT`, so it only worked for plain `http://` instances. Pinning the client also removes the SPI ambiguity of two sync HTTP clients on the classpath. A `ProxyErrorInterceptor` (`ExecutionInterceptor#modifyException`) names the proxy `host:port` for a 407, for a connect-phase failure (`ConnectException`/`NoRouteToHostException`/`UnknownHostException`/Apache `ConnectTimeoutException`, matched by `instanceof`), and — on an `https://` endpoint only — for a service error with no error code, which is how a refused CONNECT (e.g. a proxy ACL answering 403/502) arrives: Apache catches its `TunnelRefusedException` and returns the proxy's own response, so the SDK sees a plain `DynamoDbException` (the interceptor words it as "may have refused the CONNECT", since status alone cannot prove it). Any other client-side failure (read timeout, reset by the instance) is returned unchanged; it must return the original exception type for service exceptions
  - **DataArts**: the JDK `HttpClient` was replaced by OkHttp (`DataArtsHttpClient`, already on the compile classpath through `huaweicloud-sdk-core`, nothing added to the build). The JDK blocks Basic proxy auth on HTTPS tunnels unless the JVM-wide `jdk.http.auth.tunneling.disabledSchemes` property is changed — not acceptable in a shared worker — and DataArts endpoints are always HTTPS. Signing (`AKSKSigner`), the raw-value path/query encoding rule, the "add `Content-Type` only if absent" rule and the `X-Security-Token` handling are transport-independent and unchanged; the proxy authenticator gives up after one rejected attempt, is installed even without credentials ("requires authentication" hint), and redirects are not followed so the proxy password cannot reach a redirect target. `StartJobRun`'s `kill()` path (`stopQuietly`) builds its client from the same config, so it is proxied too
  - **`ces/Trigger`** copies the connection fields into its `Query` delegate and must forward `.proxy(proxy)` there; the OBS and DIS triggers build clients from their own config
  - **Not HTTP / partly applied:** DMS Kafka ignores the property (it never calls `huaweiClientConfig`); DMS RocketMQ and `KooCLI` only use it for the JVM-side `temporaryCredentials` exchange — broker traffic and the in-container `hcloud`/`curl` do not go through it (follow-up)
  - Tests use `TestProxy` (an in-process proxy answering `407` until the right Basic `Proxy-Authorization`, then forwarding plain HTTP and tunnelling `CONNECT`, recording what it let through). WireMock's certificate cannot be trusted by the SDK clients, so the HTTPS `CONNECT` cases assert the authenticated `CONNECT` and stop there
- ⚠️ **GeminiDB's DynamoDB-compatible data plane authenticates against the instance's DATABASE ACCOUNT, not Huawei IAM.** `accessKeyId` must be the database username **`rwuser`** and `secretAccessKey` the **admin password set when the instance was bought** — the AK/SK property names (inherited from `AbstractConnectionInterface`, whose schema says "Huawei Cloud access key") are actively misleading here, which is why `AbstractGeminiDb` and every `geminidb` task now carry the correction in their own `@Schema` text. An IAM AK/SK fails with a bare `AccessDeniedException: auth failed` — no error code, no detail — **even when the credential is valid and `GeminiDB FullAccess` is correctly scoped to the instance's project**, so the error reads like a permissions problem and isn't one. Verified live on `ap-southeast-3`, 2026-07-29, after eliminating in turn: signing region (all five of `ap-southeast-3`/`cn-north-1`/`ap-southeast-1`/`eu-west-101`/`us-east-1` fail byte-identically), credential mangling (AK 20 chars, SK 40, no whitespace), transport, and IAM scope. The discriminator that proved the key itself was good: the same AK/SK returned CES `ces.0017 "The invoker have no sufficient rights"` — a *policy* denial, which only happens after the gateway has verified the signature and resolved the principal. Switching to `rwuser` + admin password immediately produced `Cannot do operations on a non-existent table` (HTTP 400), i.e. auth succeeded. ⚠️ Corollary: **`securityToken` and `temporaryCredentials` can never work for GeminiDB** — there is no IAM in the path for an STS triple to authenticate against — so `AbstractGeminiDb.client()` throws an explanatory `IllegalArgumentException` instead of building `AwsSessionCredentials`. That also closes the old TO-VERIFY question of whether the compat layer accepts AWS's `X-Amz-Security-Token` spelling over Huawei's `X-Security-Token`: not applicable, the header is never consulted. ⚠️ **The guard runs before `huaweiClientConfig(runContext)`, not after**: `client()` inspects the raw `getSecurityToken()`/`getTemporaryCredentials()` `Property<>` fields inherited from `AbstractConnection` — rendering `securityToken` (cheap, local) but only checking `temporaryCredentials` for presence, never rendering its contents — so a `temporaryCredentials` block set on the task is rejected without ever performing the live IAM STS exchange that `huaweiClientConfig` would otherwise trigger. Getting this ordering backwards (checking the already-resolved `HuaweiClientConfig` instead) silently reintroduces a real IAM round-trip per execution and, on an exchange failure, surfaces an unrelated IAM error instead of this message. The misleading inherited `@Schema` on `accessKeyId`/`secretAccessKey`/`securityToken` (from `AbstractConnectionInterface`, correct for every other service) is overridden in `AbstractGeminiDb` with GeminiDB-specific wording — `AbstractConnectionInterface` itself is untouched. ⚠️ `dynamodb-local` accepts *any* credential, so no unit test can catch a regression in the real wire behaviour here — `PutItemTest#putItem_withSecurityToken_isRejectedUpFront` (direct `securityToken`) and `PutItemTest#putItem_withTemporaryCredentials_isRejectedUpFrontWithoutIamCall` (`temporaryCredentials`, bounded by a short timeout so a regression fails fast instead of hanging on a live IAM call) assert the guard rather than the wire behaviour, deliberately
- The GeminiDB data-plane port is **8000**, fixed: it cannot be chosen at creation or changed afterwards (a high-availability port **80** is also documented). **8635 is the Cassandra/CQL port** of the underlying kernel and does not speak the DynamoDB protocol — the docs and examples used to show `https://192.168.0.10:8635`, which cannot work. Plain `http://` is correct unless SSL was enabled on the instance; there is no certificate-skip escape hatch in `AbstractGeminiDb`
- GeminiDB instances are addressed by a **per-instance connection address** (`endpoint`, mandatory `Property<String>`), never a region-derived host — this is the one Huawei service in this plugin where `region` has no bearing on routing. `region` is still required by the SDK's SigV4 signer and defaults to a placeholder (`cn-north-1`) purely for signing; document it as such wherever it's exposed
- `AbstractGeminiDb.objectFrom(Object)` falls back to `toString()` for any type it doesn't special-case (notably numbers), so numeric attributes are written as DynamoDB `S` (string), not `N` — an inherited limitation from the upstream `io.kestra.plugin.aws.dynamodb.AbstractDynamoDb` this class is ported from, not a new gap
- `Query`/`Scan` read a single response page and do **not** paginate across `LastEvaluatedKey`; `warnIfTruncated` logs an INFO message whenever the response is truncated so large result sets aren't silently cut short — bounded `limit` (1-1000, default 100, enforced at render time via `renderedLimit()` rather than `@Min`/`@Max` — `Property<>` has no Hibernate ValueExtractor) caps how much is read per page
- GeminiDB test gate: `GEMINIDB_TESTS=true` is reserved for a future live-cloud-only test, but none exists yet — the default-path tests run **unconditionally** against `amazon/dynamodb-local` (started via `docker-compose-ci.yml`, unconditionally in `.github/setup-unit.sh`, no credential-based branching like the OBS/MinIO fallback) since DynamoDB Local speaks the identical wire protocol GeminiDB exposes
- SWR SDK: `com.huaweicloud.sdk:huaweicloud-sdk-swr` (version managed by `huaweicloud-sdk-bom`); the registry-credential API lives in `com.huaweicloud.sdk.swr.v2` (`SwrClient.createSecret`); `SwrRegion.valueOf(region)` for known regions with fallback to `withEndpoint` for unknown ones, using the CES-style suffix-first ordering so an explicit `endpointSuffix` always wins for sovereign clouds
- ⚠️ **`GetAuthToken` has no `durationSeconds` property**, unlike AWS ECR's `GetAuthToken`: inspecting the actual `huaweicloud-sdk-swr` request model (`CreateSecretRequest`, verified via `javap` against the resolved 3.1.206 jar) shows it exposes only a `projectname` field — no duration/TTL parameter exists on SWR's `createSecret` API for the client to set. The issued credential's validity window is entirely SWR-controlled; `expiry` in the output is SWR's `X-Swr-Expireat` header (ISO-8601 UTC, e.g. `2026-07-23T08:46:07.811000Z`, verified against a live account) parsed to an `Instant` — an absent/unparseable value logs a warning and yields `null` rather than failing the task. Do not add a `durationSeconds` property without first re-verifying against a newer SDK version that the field actually exists
- **No `projectId` fail-fast on a custom endpoint** — unlike CES/SMN/DLI/EventGrid/DIS, SWR's `createSecret` path (`/v2/manage/utils/secret`) has no `{project_id}` segment (confirmed via the SDK's embedded `HttpRequestDef` metadata), so `AbstractSwr.client()` deliberately omits the `requireProjectIdForCustomEndpoint` guard those other services carry. Do not copy that guard into `AbstractSwr`/`SwrUtils`
- `GetAuthToken` decodes `auths.<registry-host>.auth` (base64 `username:password`, per-registry map keyed by host) in preference to parsing the human-readable `X-Swr-Dockerlogin` response header — the map is structured data and only falls back to header-parsing when `auths` comes back empty. `password` is wrapped in `EncryptedString`, mirroring how AWS ECR's `GetAuthToken` encrypts its token
- SWR unit tests are WireMock-based and run unconditionally; no live-cloud integration test gate exists yet for SWR
- RFS SDK: `com.huaweicloud.sdk:huaweicloud-sdk-aos` (version managed by `huaweicloud-sdk-bom`; RFS's SDK artifact uses the internal service name AOS); the stack API lives in `com.huaweicloud.sdk.aos.v1` (`AosClient`). The real API host is `rfs.<region>.<suffix>` for **every** region (`aos` is only the SDK artifact name); `RfsUtils.rfsEndpoint` derives with the `rfs.` prefix accordingly. `AbstractRfs.client()` uses `AosRegion.valueOf(region)` for standard regions (enables project-id auto-discovery), but **bypasses the SDK enum for sovereign regions** and derives the endpoint itself — because the AOS SDK hard-codes `EU_WEST_101` to `https://aos.myhuaweicloud.eu`, which lacks the region segment and does not resolve (DNS failure). `RfsUtils.SOVEREIGN_SUFFIXES` maps `eu-west-101` → `myhuaweicloud.eu`, so it derives the working `rfs.eu-west-101.myhuaweicloud.eu` with zero config; an explicit `endpointSuffix` still forces suffix-derived resolution for any region. Deriving bypasses the SDK's project auto-discovery, so `projectId` is required for sovereign regions (and any custom endpoint)
- RFS v1 APIs embed the project ID in the request path (`/v1/{project_id}/stacks/...`), same failure mode as CES/SMN/DLI/EventGrid/DIS: a custom endpoint (`endpointOverride`/`endpointSuffix`) bypasses the SDK's automatic project discovery, so `AbstractRfs.client()` fails fast requiring `projectId` whenever a custom endpoint is set
- RFS models Terraform/HCL templates and variables as separate inputs from CloudFormation-style JSON/YAML: `Create` requires exactly one of `templateBody`/`templateUri` and allows at most one of `vars`/`varsBody`/`varsUri`. There is no `templateId`/`templateVersion` (private template) field on `CreateStackRequestBody`/`DeployStackRequestBody` despite that being considered during design — the RFS v1 SDK only supports inline or OBS-hosted templates on these two endpoints, so private-template references are out of scope
- `createStack` (HTTP 201) and `deployStack` (HTTP 202) are both asynchronous and require a `Client-Request-Id` header (`java.util.UUID.randomUUID()`); there is no SDK waiter, so `Create`/`Delete` poll `getStackMetadata` directly. Non-terminal statuses are `DEPLOYMENT_IN_PROGRESS`/`ROLLBACK_IN_PROGRESS`/`DELETION_IN_PROGRESS`; terminal statuses are the `*_COMPLETE`/`*_FAILED` values. Only `DEPLOYMENT_COMPLETE` counts as a successful deploy — `CREATION_COMPLETE` means the stack shell was created but never deployed (an anomaly, since `Create` always supplies a template) and `ROLLBACK_COMPLETE` means the deploy failed and was rolled back, so both are treated as failures alongside `DEPLOYMENT_FAILED`/`ROLLBACK_FAILED`
- When `Create` finds an existing stack whose status `RfsService.isInProgress(...)` (another `Create`/`Delete` still running, or a prior `wait=false` deploy), it fails fast with an actionable `IllegalStateException` rather than firing `deployStack` onto a non-terminal stack (behavior against a mid-deletion stack is unverified). The first poll after a create/deploy submission tolerates a propagation 404 with bounded retries (`RfsService.POST_CREATE_PROPAGATION_RETRIES`, at `interval`) before failing; subsequent polls treat a 404 as the stack vanishing (genuinely exceptional). `RfsService.sleepOrThrow(...)` is the shared interruptible-sleep helper used by both poll loops
- Long `wait=true` polls reuse the one client/credentials built at the start of `run()`, so `temporaryCredentials` whose `durationSeconds` is shorter than the deployment expire mid-poll (same limitation documented for OBS/DMS long-running tasks) — use long-lived AK/SK or a generous `durationSeconds` for long-running stacks; documented in the RFS doc's Gotchas. Neither `Create` nor `Delete` overrides `kill()` (a stack is long-lived infra; `Delete` is the explicit teardown, mirroring MRS `CreateClusterAndSubmitJob`) — documented in each task's class-level `@Schema`
- RFS has no `DELETION_COMPLETE` status: a stack that finished deleting simply stops existing, surfaced as an HTTP 404 on the next `getStackMetadata` call. `Delete` polls until 404 (success) or `DELETION_FAILED` (throws)
- On a failed deploy/delete, `RfsService.describeFailure(...)` best-effort calls `listStackEvents` (scoped to `deploymentId` for `Create`) and appends the real cause to the thrown message. RFS reports the underlying Terraform error (e.g. `init`/provider-resolution failures) as a **`LOG`-type** `StackEvent`, not `ERROR`, so `isRelevantFailureEvent` matches ERROR/`*_FAILED` types **plus** any LOG event whose message contains a failure keyword (`FAILURE_KEYWORDS`). It never throws — a missing `listStackEvents` permission just falls back to the "check the RFS console" hint. Bounded by `FAILURE_EVENTS_LIMIT`/`MAX_REPORTED_EVENTS`/`MAX_EVENT_MESSAGE_CHARS`
- RFS integration test gate: none defined yet — all RFS tests (`RfsUtilsTest`, `CreateTest`, `DeleteTest`) are WireMock-based and run unconditionally; no live-cloud-only test exists for this service yet

## References

- https://kestra.io/docs/plugin-developer-guide
- https://kestra.io/docs/plugin-developer-guide/contribution-guidelines
