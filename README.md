# soap-to-rest-bridge

[![ci](https://github.com/keerthikondisetty/soap-to-rest-bridge/actions/workflows/ci.yml/badge.svg)](https://github.com/keerthikondisetty/soap-to-rest-bridge/actions/workflows/ci.yml) [![licence](https://img.shields.io/badge/licence-MIT-blue.svg)](LICENSE)

A REST API in front of a SOAP service you do not control.

The mapping is the easy part. What makes an integration survivable is what it
does when the far side is slow, broken, or answering a question you did not
ask, and every one of those arrives looking identical: HTTP 500 with an XML
body.

```bash
make run    # http://localhost:8084, WSDL at /ws/inventory.wsdl
make demo   # six failures, six status codes, with timings
make test   # 10 tests, all against a real SOAP endpoint
```

## Four failures, four status codes

Real output from `make demo`:

```
in stock       HTTP 200  0.061s   {"sku":"SKU-1001","inStock":true,...}
out of stock   HTTP 200  0.010s   {"sku":"SKU-1003","inStock":false,...}
not found      HTTP 404  0.016s   {"title":"Product not found",...}
bad sku        HTTP 400  0.008s   {"title":"Invalid request",...}
vendor down    HTTP 502  0.648s   {"title":"Inventory unavailable",...}
no answer      HTTP 504  9.630s   {"title":"Inventory timed out",...}
breaker open   HTTP 503  0.004s   {"title":"Inventory calls suspended",...}
```

Those four failures all come back from the SOAP side as HTTP 500 with a fault
body. A bridge that looks at the status code returns 500 for all of them, and
then nobody downstream can tell "this will never work" from "try again in a
minute". They either retry forever against a product that does not exist, or
give up on a request that would have succeeded.

The fault code is what separates them. `CLIENT` (Sender in SOAP 1.2) means the
request was wrong and will stay wrong. `SERVER` (Receiver) means the far side
failed and it might work later. So:

```java
if ("PRODUCT_NOT_FOUND".equals(reason)) {
    return new ProductNotFoundException(sku);
}
if ("Client".equalsIgnoreCase(code) || "Sender".equalsIgnoreCase(code)) {
    return new IllegalArgumentException("inventory rejected the request: " + reason);
}
return new InventoryUnavailableException("inventory fault: " + reason, fault);
```

An unrecognised client fault becomes a 400, not a 502. It means this bridge
sent something wrong, and calling that a vendor outage sends whoever is on call
to the wrong company.

## The timeout is the thing that takes services down

```java
SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
factory.setConnectTimeout(2000);
factory.setReadTimeout(3000);
```

A `WebServiceTemplate` with no message sender configured has timeouts of zero,
and zero means wait forever.

This does not show up in testing. A broken vendor in testing refuses the
connection and you get an error in milliseconds. The one that takes you down
accepts the connection and then says nothing, and every request thread that
touches it is gone until somebody restarts the pod. Your service is down
because of an outage in someone else's.

`SKU-SLOW` in the vendor stub takes eight seconds, so the test can assert the
504 rather than describe it.

**The honest trade-off**: look at the 9.6 seconds on that row. Three attempts
at a three second timeout, plus backoff. The per-call timeout is bounded and
the total is not, which is a real problem if the caller's own patience is five
seconds. Fixing it properly means a deadline for the whole operation rather
than a limit per attempt, and I would rather write that down than pretend the
number is fine.

## Retry and the circuit breaker

Retry fires for exactly two exceptions:

```yaml
retry-exceptions:
  - com.keerthi.bridge.client.InventoryUnavailableException
  - com.keerthi.bridge.client.InventoryTimeoutException
```

Not `ProductNotFoundException`. Retrying a business answer is three calls to be
told the same no, and during an incident it triples the load on a system that
is already struggling. `ProductBridgeTest` asserts the call count on the far
side is 1 for a missing product and 3 for a broken vendor, because "the retry
config is correct" is exactly the kind of thing everybody believes without
checking.

This operation is a read, so retrying it is safe. The same annotation on an
order submission creates three orders. Whether the vendor supports idempotency
keys is the question to ask before adding it, and the answer is usually no.

The breaker exists so a failing vendor stops receiving traffic it cannot
serve, which is what lets it recover. The test asserts the call count stops
increasing once it opens, not just that the status code changed.

```yaml
minimum-number-of-calls: 10
ignore-exceptions:
  - com.keerthi.bridge.client.ProductNotFoundException
```

Ten, because a breaker that opens on two failures trips on ordinary noise, and
one that trips on noise gets disabled by whoever is on call at 3am.

`ignore-exceptions` matters more than it looks. Without it a crawler asking
for products that do not exist opens the breaker and takes out the products
that do. That is a real failure mode and it looks exactly like a vendor outage
in every dashboard you have.

An open breaker refuses healthy requests too. That is correct, and there is a
test naming it, because it surprises people: the breaker has decided the
integration is down and it cannot know this one request would have worked.

## Contract first

The XSD is the source of truth and the Java classes are generated from it at
build time. Nothing generated is checked in, because a generated file in git
is a file somebody eventually edits by hand.

The other direction, annotating Java classes and letting a WSDL fall out,
means the contract changes whenever somebody refactors, and the first anyone
hears about it is when the far side stops parsing your messages.

The schema is enforced rather than decorative:

```xml
<xs:simpleType name="Sku">
  <xs:restriction base="xs:string">
    <xs:pattern value="SKU-[A-Z0-9-]{1,20}"/>
  </xs:restriction>
</xs:simpleType>
```

With a `PayloadValidatingInterceptor` in front of the endpoint, a sku that does
not match comes back as a client fault from the XML layer before any handler
runs. Both sides can read that rule in the same file, which a null check in a
service method does not give you. Responses are validated too, so a change here
that starts emitting something the contract disallows fails the build rather
than the consumer.

## XML means XXE

An external entity in a DOCTYPE makes the parser fetch a URL and paste the
result into the document. Point it at `file:///etc/passwd` and echo the field
back and the response contains the file; point it at an internal address and
your parser is a port scanner behind the firewall.

Spring WS turns out to be safe here with no configuration at all. SAAJ runs
incoming messages through a `RejectDoctypeSaxFilter`, so a DOCTYPE is refused
outright and nothing ever gets the chance to expand the entity. I confirmed
that from the stack trace rather than assuming it.

`XmlSecurityTest` sends the attack anyway. It is not asserting my
configuration, it is asserting the property, and the property is what survives
a library upgrade.

## The vendor is in this repository

`legacy/` is a real SOAP endpoint serving a real WSDL over real HTTP. It is
here so the repo runs without an account with a supplier, and two skus
misbehave on purpose, because the interesting parts of an integration are the
failures and a stub that always succeeds cannot demonstrate any of them.

| sku | what it does |
|---|---|
| `SKU-1001`, `SKU-1002` | normal |
| `SKU-1003` | exists, zero stock |
| `SKU-9999` | business fault, CLIENT |
| `SKU-BOOM` | system fault, SERVER |
| `SKU-SLOW` | accepts the request and answers in 8 seconds |

Nothing about the client changes if you point `INVENTORY_URL` at a real
server.

There are no mocks in the tests. A mocked `WebServiceTemplate` returns whatever
exception you tell it to, which proves the mapping code compiles and nothing
else. Everything worth testing lives between the two sides: whether a fault
really arrives as HTTP 500, whether a read timeout really surfaces as a
`SocketTimeoutException`, whether the schema really rejects a bad sku. A mock
answers all three by assumption.

## The response shape is not the vendor's shape

```java
public record ProductResponse(String sku, String name, int availableQuantity,
                              int priceCents, boolean inStock) { }
```

If the generated class went out as JSON, the vendor's field names and their
next schema change would both become your public API. `warehouse` is dropped
because it is an internal detail of theirs, and `inStock` is derived here
because it is a decision, not a field.

## Layout

```
xsd/inventory.xsd  the contract, and the only source of the generated classes
legacy/            the vendor stub: endpoint, faults, WSDL config
client/            the SOAP half: timeouts, fault translation, retry, breaker
web/               the REST half: records, and four exceptions to four codes
```

## Licence

MIT.
