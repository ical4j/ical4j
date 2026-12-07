package net.fortuna.ical4j.model;

import net.fortuna.ical4j.model.property.DateListProperty;
import net.fortuna.ical4j.model.property.DateProperty;
import net.fortuna.ical4j.model.property.UtcProperty;
import net.fortuna.ical4j.model.property.XProperty;
import net.fortuna.ical4j.util.CompatibilityHints;
import org.apache.commons.codec.DecoderException;
import org.jspecify.annotations.Nullable;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Provides a configurable builder for creating {@link Property} instances from {@link String} values.
 *
 * You can specify an arbitrary list of supported property factories, and a list of property names to ignore.
 */
public class PropertyBuilder extends AbstractContentBuilder {

    private final List<PropertyFactory<?>> factories;

    @SuppressWarnings("NullAway.Init") // must be set before build()
    private String name;

    private @Nullable String prefix;

    @SuppressWarnings("NullAway.Init") // must be set before build()
    private String value;

    private final List<Parameter> parameters = new ArrayList<>();

    private @Nullable TimeZoneRegistry timeZoneRegistry;

    private @Nullable ZoneId defaultTimeZone;

    public PropertyBuilder() {
        this(new ArrayList<>());
    }

    public PropertyBuilder(List<PropertyFactory<? extends Property>> factories) {
        this.factories = factories;
    }

    /**
     * Set the list of property factories supporting this builder instance.
     * @param factories a list of property factories
     * @return the builder instance
     * @deprecated preference the constructor option for specifying factories
     */
    @Deprecated
    public PropertyBuilder factories(List<PropertyFactory<?>> factories) {
        this.factories.clear();
        this.factories.addAll(factories);
        return this;
    }

    public PropertyBuilder name(String name) {
        var nameParts = name.split("\\.");
        if (nameParts.length > 1) {
            this.prefix = String.join(".", Arrays.copyOfRange(nameParts, 0, nameParts.length - 1));
            this.name = nameParts[nameParts.length-1];
        } else {
            this.name = name;
        }
        return this;
    }

    public boolean hasName(String name) {
        return name.equalsIgnoreCase(this.name);
    }

    /**
     * @return true if the property name set on this builder is an experimental (X-) name, otherwise false
     */
    public boolean hasExperimentalName() {
        return name != null && isExperimentalName(name);
    }

    public PropertyBuilder value(String value) {
        // remove any trailing whitespace (and control characters, as String#trim did). Leading whitespace belongs to
        // a TEXT value (RFC 5545 section 3.3.11), so it is only removed for other value types, in build()..
        int end = value.length();
        while (end > 0 && value.charAt(end - 1) <= ' ') {
            end--;
        }
        this.value = value.substring(0, end);
        return this;
    }

    public PropertyBuilder parameter(Parameter parameter) {
        parameters.add(parameter);
        return this;
    }

    public PropertyBuilder timeZoneRegistry(@Nullable TimeZoneRegistry timeZoneRegistry) {
        this.timeZoneRegistry = timeZoneRegistry;
        return this;
    }

    public PropertyBuilder defaultTimeZone(@Nullable ZoneId defaultTimeZone) {
        this.defaultTimeZone = defaultTimeZone;
        return this;
    }

    public Property build() {

        // remove TZID parameters for FORM #2 dates..
        if (CompatibilityHints.isHintEnabled(CompatibilityHints.KEY_RELAXED_PARSING)) {
            parameters.removeIf(p -> "UTC".equals(p.getValue()));
        }

        // leading whitespace is removed for parsing typed values (dates, URIs, numbers..), and restored below
        // for a TEXT value..
        final var trimmedValue = value.trim();

        Property property = null;

        for (PropertyFactory<?> factory : factories) {
            if (factory.supports(name)) {
                property = factory.createProperty(new ParameterList(parameters), trimmedValue);
                if (property instanceof DateProperty) {
                    DateProperty<?> dateProp = (DateProperty<?>) property;
                    // don't set timezone on UTC-formatted properties..
                    if (!(dateProp instanceof UtcProperty)) {
                        dateProp.setTimeZoneRegistry(timeZoneRegistry);
                        dateProp.setDefaultTimeZone(defaultTimeZone);
                        property.setValue(trimmedValue);
                    }
                } else if (property instanceof DateListProperty) {
                    DateListProperty<?> dateListProperty = (DateListProperty<?>) property;
                    dateListProperty.setTimeZoneRegistry(timeZoneRegistry);
                    dateListProperty.setDefaultTimeZone(defaultTimeZone);
                    property.setValue(trimmedValue);
                }
                break;
            }
        }

        if (property == null) {
            if (isExperimentalName(name)) {
                property = new XProperty(name, new ParameterList(parameters), trimmedValue);
            } else if (allowIllegalNames()) {
                property = new XProperty(name, new ParameterList(parameters), trimmedValue);
            } else {
                throw new IllegalArgumentException("Illegal property [" + name + "]");
            }
        }

        if (property.usesTextEscaping()) {
            String decodedValue;
            try {
                decodedValue = PropertyCodec.INSTANCE.decode(value);
            } catch (DecoderException e) {
                decodedValue = value;
            }
            property.setValue(decodedValue);
        }

        if (prefix != null) {
            property.setPrefix(prefix);
        }

        return property;
    }
}
