package de.cronn.reflection.util;

import static org.assertj.core.api.Assertions.*;

import de.cronn.reflection.util.immutable.ImmutableProxy;
import java.beans.PropertyDescriptor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The code examples of the Javadoc. They are included via {@code {@snippet}}, so that the compiler
 * and the assertions keep them up to date.
 */
class JavadocExamplesTest {

  @Test
  void propertyUtils() {
    // @start region=propertyUtils
    Person person = new Person();
    PropertyUtils.write(person, "name", "Alice");

    PropertyDescriptor name = PropertyUtils.getPropertyDescriptorByName(person, "name");
    String value = PropertyUtils.read(person, name); // "Alice"

    // a getter reference instead of a string, so that a rename of the getter does not go unnoticed
    String propertyName = PropertyUtils.getPropertyName(person, Person::getName); // "name"
    // @end region=propertyUtils

    assertThat(value).isEqualTo("Alice");
    assertThat(propertyName).isEqualTo("name");
  }

  @Test
  void getPropertyName() {
    // @start region=getPropertyName
    String propertyName = PropertyUtils.getPropertyName(Person.class, Person::getName); // "name"
    // @end region=getPropertyName

    assertThat(propertyName).isEqualTo("name");
  }

  @Test
  void immutableProxy() {
    // @start region=immutableProxy
    Person person = new Person();
    person.setName("Alice");

    Person view = ImmutableProxy.create(person);
    String name = view.getName(); // "Alice"
    person.setName("Bob");
    String changedName = view.getName(); // "Bob", the view reflects changes to the original
    // view.setName("Carol") throws an UnsupportedOperationException
    // @end region=immutableProxy

    assertThat(name).isEqualTo("Alice");
    assertThat(changedName).isEqualTo("Bob");
    assertThatExceptionOfType(UnsupportedOperationException.class)
        .isThrownBy(() -> view.setName("Carol"));
  }

  @Test
  void classUtils() throws Exception {
    // @start region=classUtils
    Method getter = ClassUtils.getMethod(Person.class, Person::getName); // Person.getName()
    String getterName = ClassUtils.getMethodName(Person.class, Person::getName); // "getName"
    String resetName = ClassUtils.getVoidMethodName(Person.class, Person::reset); // "reset"
    // @end region=classUtils

    assertThat(getter).isEqualTo(Person.class.getMethod("getName"));
    assertThat(getterName).isEqualTo("getName");
    assertThat(resetName).isEqualTo("reset");
  }

  @Test
  void immutableProxyDeep() {
    // @start region=immutableProxyDeep
    Person person = new Person();
    person.setName("Alice");
    person.setAddress(new Address());
    person.getNicknames().add("Al");

    Person view = ImmutableProxy.create(person);
    String name = view.getName(); // reads are delegated to the original

    // all of these throw an UnsupportedOperationException:
    // view.setName("Bob");                 a setter
    // view.getAddress().setCity("Berlin"); a setter of a nested object
    // view.getNicknames().add("Ali");      a modification of a nested list
    // @end region=immutableProxyDeep

    assertThat(name).isEqualTo("Alice");
    assertThatExceptionOfType(UnsupportedOperationException.class)
        .isThrownBy(() -> view.setName("Bob"));
    assertThatExceptionOfType(UnsupportedOperationException.class)
        .isThrownBy(() -> view.getAddress().setCity("Berlin"));
    assertThatExceptionOfType(UnsupportedOperationException.class)
        .isThrownBy(() -> view.getNicknames().add("Ali"));
  }

  @Test
  void getRealClass() {
    // @start region=getRealClass
    Person view = ImmutableProxy.create(new Person());

    Class<Person> realClass = ClassUtils.getRealClass(view); // Person.class, not the proxy class
    // @end region=getRealClass

    assertThat(realClass).isEqualTo(Person.class);
    assertThat(view.getClass()).isNotEqualTo(Person.class);
  }

  public static class Person {
    private String name;
    private Address address;
    private final List<String> nicknames = new ArrayList<>();

    public String getName() {
      return name;
    }

    public void setName(String name) {
      this.name = name;
    }

    public Address getAddress() {
      return address;
    }

    public void setAddress(Address address) {
      this.address = address;
    }

    public List<String> getNicknames() {
      return nicknames;
    }

    public void reset() {
      name = null;
    }
  }

  public static class Address {
    private String city;

    public String getCity() {
      return city;
    }

    public void setCity(String city) {
      this.city = city;
    }
  }
}
