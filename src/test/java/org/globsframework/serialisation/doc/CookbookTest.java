package org.globsframework.serialisation.doc;

import org.globsframework.core.metamodel.GlobType;
import org.globsframework.core.metamodel.GlobTypeBuilder;
import org.globsframework.core.metamodel.GlobTypeBuilderFactory;
import org.globsframework.core.metamodel.fields.GlobArrayField;
import org.globsframework.core.metamodel.fields.GlobUnionField;
import org.globsframework.core.metamodel.fields.IntegerField;
import org.globsframework.core.metamodel.fields.StringField;
import org.globsframework.core.model.Glob;
import org.globsframework.serialisation.BinReader;
import org.globsframework.serialisation.BinReaderFactory;
import org.globsframework.serialisation.BinWriter;
import org.globsframework.serialisation.BinWriterFactory;
import org.globsframework.serialisation.model.FieldNumber;
import org.globsframework.serialisation.model.UnionType;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;

import static org.junit.Assert.*;

/**
 * Executes the snippets and claims of {@code doc/cookbook.md}. When one of them changes, change the
 * other.
 */
public class CookbookTest {

    public static class Address {
        public static final GlobType TYPE;
        public static final StringField CITY;

        static {
            GlobTypeBuilder builder = GlobTypeBuilderFactory.create("Address");
            CITY = builder.declareStringField("city", FieldNumber.create(1));
            TYPE = builder.build();
        }
    }

    public static class Person {
        public static final GlobType TYPE;
        public static final StringField NAME;
        public static final IntegerField AGE;
        public static final GlobArrayField<Address> ADDRESSES;
        public static final StringField NICKNAME;   // no FieldNumber: never written

        static {
            GlobTypeBuilder builder = GlobTypeBuilderFactory.create("Person");
            NAME = builder.declareStringField("name", FieldNumber.create(1));
            AGE = builder.declareIntegerField("age", FieldNumber.create(2));
            ADDRESSES = builder.declareGlobArrayField("addresses", () -> Address.TYPE, FieldNumber.create(3));
            NICKNAME = builder.declareStringField("nickname");
            TYPE = builder.build();
        }
    }

    public static class Company {
        public static final GlobType TYPE;
        public static final StringField NAME;

        static {
            GlobTypeBuilder builder = GlobTypeBuilderFactory.create("Company");
            NAME = builder.declareStringField("name", FieldNumber.create(1));
            TYPE = builder.build();
        }
    }

    public static class Asset {
        public static final GlobType TYPE;
        public static final GlobUnionField OWNER;

        static {
            GlobTypeBuilder builder = GlobTypeBuilderFactory.create("Asset");
            OWNER = builder.declareGlobUnionField("owner",
                    List.of(() -> Address.TYPE, () -> Company.TYPE),
                    FieldNumber.create(4),
                    UnionType.create(UnionType.ChoiceType.create("Address", 1),
                                     UnionType.ChoiceType.create("Company", 2)));
            TYPE = builder.build();
        }
    }

    private static Glob person() {
        return Person.TYPE.instantiate()
                .set(Person.NAME, "Marc")
                .set(Person.AGE, 42)
                .set(Person.NICKNAME, "marco")   // not serialized
                .set(Person.ADDRESSES, new Glob[]{Address.TYPE.instantiate().set(Address.CITY, "Paris")});
    }

    @Test
    public void roundTrip() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        BinWriter binWriter = BinWriterFactory.create().createFromStream(out);
        binWriter.write(person());

        BinReader binReader = BinReaderFactory.create().createFromStream(new ByteArrayInputStream(out.toByteArray()));
        Glob read = binReader.read(Person.TYPE);
        assertEquals("Marc", read.get(Person.NAME));
        assertEquals(42, read.get(Person.AGE).intValue());
        assertEquals("Paris", read.get(Person.ADDRESSES)[0].get(Address.CITY));
        assertFalse(read.isSet(Person.NICKNAME));   // no FieldNumber → not on the wire
    }

    @Test
    public void writeCollectionAndReadArray() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        BinWriter binWriter = BinWriterFactory.create().createFromStream(out);
        binWriter.write(List.of(person(), person()));

        BinReader binReader = BinReaderFactory.create().createFromStream(new ByteArrayInputStream(out.toByteArray()));
        Glob[] read = binReader.readArray(Person.TYPE);
        assertEquals(2, read.length);
        assertEquals("Marc", read[1].get(Person.NAME));
    }

    @Test
    public void unknownFieldNumberIsSkipped() {
        // a stream written with an extra field number 99 must still read with a type that does not know it
        GlobTypeBuilder builder = GlobTypeBuilderFactory.create("Person");
        StringField name = builder.declareStringField("name", FieldNumber.create(1));
        IntegerField age = builder.declareIntegerField("age", FieldNumber.create(2));
        builder.declareGlobArrayField("addresses", () -> Address.TYPE, FieldNumber.create(3));
        builder.declareIntegerField("shoeSize", FieldNumber.create(99));   // unknown to Person.TYPE above
        GlobType wider = builder.build();

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        BinWriter binWriter = BinWriterFactory.create().createFromStream(out);
        binWriter.write(wider.instantiate().set(name, "Marc").set(age, 42).set(wider.getField("shoeSize").asIntegerField(), 43));

        BinReader binReader = BinReaderFactory.create().createFromStream(new ByteArrayInputStream(out.toByteArray()));
        Glob read = binReader.read(Person.TYPE);   // older type: skips field 99
        assertEquals("Marc", read.get(Person.NAME));
        assertEquals(42, read.get(Person.AGE).intValue());
    }

    @Test
    public void unionRoundTrip() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        BinWriterFactory.create().createFromStream(out)
                .write(Asset.TYPE.instantiate().set(Asset.OWNER, Company.TYPE.instantiate().set(Company.NAME, "ACME")));

        Glob read = BinReaderFactory.create().createFromStream(new ByteArrayInputStream(out.toByteArray())).read(Asset.TYPE);
        Glob owner = read.get(Asset.OWNER);
        assertSame(Company.TYPE, owner.getType());
        assertEquals("ACME", owner.get(Company.NAME));
    }
}
