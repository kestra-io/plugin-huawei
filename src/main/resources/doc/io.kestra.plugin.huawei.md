# How to use the Huawei Cloud plugin

Tasks and triggers for Huawei Cloud services, spanning object storage, identity and access management, messaging, data integration, monitoring, serverless functions, CLI access, and notifications. See the full list below.

## Services

- **OBS** (`io.kestra.plugin.huawei.obs`): upload, download, list, copy, delete, batch-delete, create and delete buckets, and trigger flows on new objects.
- **IAM** (`io.kestra.plugin.huawei.iam`): exchange long-lived credentials for short-lived STS credentials.
- **DMS for Kafka** (`io.kestra.plugin.huawei.dms.kafka`): produce, consume, and trigger on messages using the Apache Kafka protocol.
- **DMS for RocketMQ** (`io.kestra.plugin.huawei.dms.rocketmq`): publish, consume, and trigger on messages using the Apache RocketMQ protocol.
- **DataArts Studio** (`io.kestra.plugin.huawei.dataarts`): start, monitor, and stop DataArts Factory batch job runs.
- **CES** (`io.kestra.plugin.huawei.ces`): push custom metrics, query metric statistics, and trigger flows on metric datapoints.
- **FunctionGraph** (`io.kestra.plugin.huawei.functiongraph`): synchronously invoke a FunctionGraph function.
- **KooCLI** (`io.kestra.plugin.huawei.koocli`): run arbitrary Huawei Cloud CLI (`hcloud`) commands in a container.
- **SMN** (`io.kestra.plugin.huawei.smn`): publish notification messages to a topic.
- **DLI** (`io.kestra.plugin.huawei.dli`): run SQL queries against data in OBS or federated sources, the Huawei equivalent of AWS Athena.
- **DIS** (`io.kestra.plugin.huawei.dis`): write and consume records on a data stream, and trigger flows on new records, the Huawei equivalent of AWS Kinesis Data Streams.
- **MRS** (`io.kestra.plugin.huawei.mrs`): create clusters, submit Hadoop/Spark/Hive/Flink job steps, and delete clusters, the Huawei equivalent of AWS EMR.
- **GeminiDB for NoSQL** (`io.kestra.plugin.huawei.geminidb`): put, get, delete, query, and scan items against a GeminiDB instance's DynamoDB-Compatible data-plane API.
- **SWR** (`io.kestra.plugin.huawei.swr`): fetch a short-lived Docker/OCI registry auth token, the Huawei equivalent of AWS ECR's `GetAuthToken`.

## Authentication

Most tasks authenticate with an access key and secret key. Provide them via [Kestra secrets](https://kestra.io/docs/concepts/secret) rather than inline values. When using temporary credentials, also supply the security token.

OBS tasks can obtain short-lived credentials automatically through the `temporaryCredentials` block, set on each task. Otherwise set `region`, `accessKeyId`, and `secretAccessKey` on each task.

## Region

All tasks require a `region` (for example `eu-west-101`). Endpoints are derived from the region unless an explicit endpoint override is set.

**Exception: GeminiDB.** GeminiDB for NoSQL routes by a mandatory, per-instance `endpoint` connection address instead — there is no region-derived host. Its `region` is used only for AWS SigV4 request signing and has no effect on routing; see the [GeminiDB plugin doc](io.kestra.plugin.huawei.geminidb.md) for details.

## Running behind an authenticated HTTP proxy

Every task and trigger accepts an optional `proxy` block (connection group) with `type`, `address`, `port`, `username` and `password`:

```yaml
proxy:
  type: HTTP
  address: proxy.example.com
  port: 3128
  username: "{{ secret('PROXY_USER') }}"
  password: "{{ secret('PROXY_PASSWORD') }}"
```

- Only **HTTP** proxies are supported. When `address` is set, `type` must be `HTTP`: the default `DIRECT` and `SOCKS` are rejected. `port` is required, and `username`/`password` must be set together. Leaving `address` empty means no proxy.
- The proxy covers the Huawei SDK services, OBS, GeminiDB and DataArts, plus the inline `temporaryCredentials` exchange and `GetTemporaryCredentials`. There is no non-proxy hosts list: an explicit `proxy` always applies, even to an `endpointOverride`.
- **Not proxied:** DMS Kafka ignores the property (raw TCP). DMS RocketMQ and `KooCLI` only use it for the JVM-side `temporaryCredentials` exchange; their broker traffic and the `hcloud` binary do not go through it.
- The Huawei SDK services answer the proxy's `407` challenge only on HTTPS tunnels, which is how every Huawei Cloud endpoint is reached. An `http://` `endpointOverride` behind a proxy that requires authentication fails with HTTP 407 for those services (OBS, GeminiDB and DataArts are not affected).
