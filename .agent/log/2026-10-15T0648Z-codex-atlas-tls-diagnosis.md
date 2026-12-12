---
agent: "gpt-6"
session: "atlas-tls-diagnosis"
started: "2026-10-15"
ended: "2026-10-15T06:48Z"
scope: "Read-only activity-service/config/log investigation, ignored .agent/tmp/AtlasTlsProbe.java, .agent/BOARD.md"
status: "done"
skills: ""
---

## Task
Explain the supplied activity add failure without speculative application changes.

## Findings
- User stack trace reaches ActivityService.trackActivity:43 -> activityRepository.save -> MongoTemplate.insertDocument. The earlier user validation branch succeeded; RabbitMQ publication happens later and was not reached.
- Mongo driver 5.8.1 reports all three Atlas replica-set nodes UNKNOWN/CONNECTING because each TLS handshake receives fatal internal_error. WritableServerSelector timeout is the resulting inability to find a reachable writable node.
- Configured credential-file hosts match the cluster in the trace, and TLS is not explicitly disabled. Credential contents were not printed.
- The running activity process from the trace (PID 36116) uses C:/Users/ADMIN/.jdks/openjdk-26.0.2/bin/java.exe. Default shell Java is Microsoft JDK 21.0.12.1.

## Verified
- Direct TCP connections to all three ac-7unupcv-shard-00-00/01/02.7grq4yl.mongodb.net hosts on port 27017 succeeded.
- Credential-free Java SSLSocket probe under the actual JDK 26 reproduced fatal internal_error on every node with TLSv1.3 and TLSv1.2 (six failures).
- Same probe under JDK 21 reproduced the same error on the first node with both protocols. Therefore this is reproducible outside Spring/Mongo mapping and is not specific to only JDK 26 or TLS 1.3.
- A .NET TLS probe also failed, but its Schannel error was less specific; the Java probe is the primary evidence.
- Initial Java probe compile failed because SSLSocketFactory.getDefault has a SocketFactory return type; corrected the scratch probe cast and reran successfully.
- No database credentials were used, no documents were read/written, and no application source/configuration was changed.
- Official Atlas troubleshooting requires the client IP to be present in the project IP access list: https://www.mongodb.com/docs/atlas/troubleshoot-connection/.

## Left / next
- Check the Atlas project's Network Access / IP access list against the current application host's egress IP; add only the current IP if missing. This is a likely candidate, not a confirmed Atlas configuration diagnosis because the account console was unavailable.
- If that is correct, investigate VPN/proxy/security software or network equipment interrupting TLS, and Atlas cluster availability. TCP reachability alone does not prove TLS is allowed.
- Scratch probe remains in ignored .agent/tmp/AtlasTlsProbe.java for rechecking after external settings change. No commit/push performed.

## Follow-up: new process and confirmed active IP entry
- User supplied the same TLS failure from activity process PID 34688 and confirmed the current IP is present in Atlas Network Access with status Active.
- PID 34688 also uses OpenJDK 26.0.2. Credential-free TLSv1.2 and TLSv1.3 probes still fail with the same remote internal_error.
- Public HTTPS egress lookup returned 115.73.236.83; this is provided for comparison with the project's access entry, not proof of Atlas-side access policy correctness.
- Independent Node 24/OpenSSL probe reproduces TLS alert 80 with both TLS versions. This establishes that the current symptom is not confined to the Java driver or Spring code.
- System A lookup and Google's DNS-over-HTTPS resolve the node to 159.143.161.72. DNS-over-HTTPS SRV lookup returns exactly the three node names in the trace; no host mismatch was found.
- Node's direct SRV query separately returns ECONNREFUSED. This may require network/DNS investigation but is not the cause proven for the direct-host TLS failure.
- Atlas account/cluster state remains unavailable to the agent. Next checks are whether the target cluster is Running and whether TLS succeeds on another network after allowing that network's current IP. No application configuration or database data changed.
