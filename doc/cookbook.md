# globs-bin-serialisation cookbook

`org.globsframework:globs-bin-serialisation` — serialize Globs in a **backward-compatible binary format**: a
TLV (Type Length Value) shape in the spirit of protobuf. Each field carries a stable number, so a reader
built from an older version of the type skips what it does not know and keeps working. (The default binary
serialization in Globs core is faster but *not* backward compatible: it writes values in field-declaration
order, so both ends must share the exact same `GlobType`.) Read the core cookbook first. Every snippet is
executed by `src/test/java/org/globsframework/serialisation/doc/CookbookTest.java`: keep the two in sync.

```java
import org.globsframework.serialisation.*;               // BinWriter, BinReader, BinWriterFactory, BinReaderFactory
import org.globsframework.serialisation.model.*;           // FieldNumber, UnionType
```

## Declaring a type: every field gets a FieldNumber

Fields without a `FieldNumber` are neither written nor read:

```java
name      = builder.declareStringField("name", FieldNumber.create(1));
age       = builder.declareIntegerField("age", FieldNumber.create(2));
addresses = builder.declareGlobArrayField("addresses", () -> Address.TYPE, FieldNumber.create(3));
```

Union fields also need a stable wire index per target type:

```java
owner = builder.declareGlobUnionField("owner",
        new Supplier[]{() -> Address.TYPE, () -> Company.TYPE},
        FieldNumber.create(4),
        UnionType.create(UnionType.ChoiceType.create("Address", 1),
                         UnionType.ChoiceType.create("Company", 2)));
```

## Writing and reading

```java
ByteArrayOutputStream out = new ByteArrayOutputStream();
BinWriter binWriter = BinWriterFactory.create().createFromStream(out);
binWriter.write(person);

BinReader binReader = BinReaderFactory.create().createFromStream(new ByteArrayInputStream(out.toByteArray()));
Glob read = binReader.read(Person.TYPE);
```

- The `GlobType` is **not** written to the stream: the reader is given the type to read. A field present in
  the stream but absent from that type is skipped — that is what makes the format backward and forward
  compatible.
- `write(Collection<Glob>)` / `readArray(GlobType)` handle sequences.
- Nulls are preserved: a field explicitly set to `null` reads back as an explicit null; a field never set
  stays unset.

## Reusing writers/readers on a hot path

The reader/writer for a type are computed once and cached; build the managers upfront so no type is analysed
on the hot path:

```java
GlobTypeFieldWritersManager writers = GlobTypeFieldWritersManager.Builder.init().add(Person.TYPE).add(Address.TYPE).build();
BinWriter binWriter = BinWriterFactory.create(writers).createFromStream(out);
BinWriter.GlobWriter globWriter = binWriter.getWriter(Address.TYPE);
globWriter.write(List.of(paris, lyon));
// reading: GlobTypeFieldReadersManager.Builder… then binReader.getReader(type).readArray()
```

Both factories also accept Globs serialization streams instead of `java.io`: `create(SerializedOutput)` /
`createFromStream(SerializedInput)`.

## Pitfalls

- Never reuse a `FieldNumber`: renumbering breaks compatibility. Add new fields with fresh numbers at the end.
- The wire format is keyed by number, not name: renaming a field is safe, changing its number or type is not.
