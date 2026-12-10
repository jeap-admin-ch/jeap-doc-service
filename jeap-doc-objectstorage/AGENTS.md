# Object storage guidance

Read [uploads](../docs/uploads.md) and [bucket operations](../docs/operating-the-bucket.md)
before changing object keys, tags, publication or cleanup.

- Keep `DocStorageBucketAvailabilityCheck`: an unavailable configured bucket must fail startup.
- Compute the stored bundle's digest while spooling its bytes. It is the service's digest,
  not a value supplied by the caller.
- Keep upload and current-set keys specific to the upload attempt. A straggling attempt must
  not overwrite the winning bundle or the bytes a build's rows reference.
- Omit the tagging directive on `CopyObject` for store compatibility. Complete the separate
  `PutObjectTagging` before returning the copy as current; tagging failure must not publish
  an object that still carries the upload-expiry tag.
- Keep publication prefixes and lifecycle tags distinct. Never introduce whole-bucket or
  age-based expiry for current documentation, published parts or search indexes.
- Shared files are reusable only when their entity tag matches the bytes being published,
  not merely because the key exists.
- Preserve specific upload exceptions before wrapping infrastructure failures. On a truncated
  stream, derive length information from bytes actually read; the servlet container can fail
  before a final length check.
- HTML parsing belongs behind `HtmlText`, not in this adapter.

Use the adapter tests on `RustFsTestContainerBase` for storage behavior. Changes to publication
also need the affected web tests to prove that the stored paths are served.
