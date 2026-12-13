/*
 * Copyright 2026 Allette Systems (Australia)
 * http://www.allette.com.au
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.pageseeder.berlioz.servlet;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.Collections;
import org.jspecify.annotations.Nullable;
import org.pageseeder.berlioz.output.OutputWriter;
import org.pageseeder.berlioz.util.SHA256;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.stream.Collectors;

/**
 * Immutable allowlisted diagnostic content of servlets or filters. Contains no servlet references or raw settings.
 *
 * <p>The content is available as written by {@link #writeTo(OutputWriter)}, or as maps through
 * {@link #entries()} and {@link #fields()}. The maps use the names of the XML/JSON schema as keys, in the
 * order written, and are unmodifiable at every level. A value is one of:
 * <ul>
 *   <li>a {@link String};</li>
 *   <li>a {@link Boolean};</li>
 *   <li>a {@link Long}, for every number;</li>
 *   <li>a {@code List<String>};</li>
 *   <li>a {@code Map<String, Object>}, for a nested object;</li>
 *   <li>a {@code List<Map<String, Object>>}, for a list of objects.</li>
 * </ul>
 * <p>A field without a value is omitted rather than mapped to <code>null</code>.
 *
 * @author Christophe Lauret
 *
 * @version 0.14.6
 * @since 0.14.3
 */
public final class ConfigurationSnapshot {
  private final String root;
  private final @Nullable String list;
  private final String item;
  private final List<Map<String, Object>> entries;
  private final Map<String, Object> fields;

  ConfigurationSnapshot(String root, List<Map<String, Object>> servlets) {
    this(root, servlets, Map.of());
  }

  /**
   * @param root     the name of the root element
   * @param servlets the servlet entries
   * @param fields   objects written after the servlets, keyed by name
   */
  ConfigurationSnapshot(String root, List<Map<String, Object>> servlets, Map<String, Object> fields) {
    this(root, "servlets", "servlet", servlets, fields);
  }

  /**
   * A snapshot with fields only, without a list of entries.
   *
   * @param root   the name of the root element
   * @param fields the fields of the root, keyed by name
   */
  ConfigurationSnapshot(String root, Map<String, Object> fields) {
    this(root, null, "", List.of(), fields);
  }

  /**
   * @param root    the name of the root element
   * @param list    the name of the JSON array of entries, or <code>null</code> for no array
   * @param item    the name of each entry
   * @param entries the entries
   * @param fields  objects written after the entries, keyed by name
   */
  ConfigurationSnapshot(String root, @Nullable String list, String item, List<Map<String, Object>> entries,
      Map<String, Object> fields) {
    this.root = root;
    this.list = list;
    this.item = item;
    this.entries = entries.stream()
        .map(ConfigurationSnapshot::freeze)
        .collect(Collectors.toUnmodifiableList());
    this.fields = freeze(fields);
  }

  /**
   * Returns the entries of this snapshot, such as the servlets or filters it describes.
   *
   * <p>A snapshot with fields only, such as the logging snapshot, has no entries.
   *
   * @return the unmodifiable entries, in the order written
   *
   * @since 0.14.6
   */
  public List<Map<String, Object>> entries() {
    return this.entries;
  }

  /**
   * Returns the fields of the root of this snapshot, written after its entries.
   *
   * @return the unmodifiable fields, in the order written
   *
   * @since 0.14.6
   */
  public Map<String, Object> fields() {
    return this.fields;
  }

  /**
   * Writes the stable XML/JSON schema.
   * @param out destination
   */
  public void writeTo(OutputWriter out) {
    out.startObject(this.root);
    String array = this.list;
    if (array != null) {
      out.startArray(array, OutputWriter.ContextOption.JSON_ONLY);
      for (Map<String, Object> entry : this.entries) {
        out.startObject(this.item);
        writeFields(out, entry);
        out.endObject();
      }
      out.endArray();
    }
    writeFields(out, this.fields);
    out.endObject();
  }

  /** @return unquoted SHA-256 fingerprint of the versioned safe content */
  public String etag() {
    try {
      ByteArrayOutputStream bytes = new ByteArrayOutputStream();
      DataOutputStream data = new DataOutputStream(bytes);
      canonical(data, "configuration-v1");
      canonical(data, this.root);
      canonical(data, this.entries);
      canonical(data, this.fields);
      return SHA256.hash(bytes.toByteArray());
    } catch (IOException ex) {
      throw new IllegalStateException("Cannot fingerprint configuration", ex);
    }
  }

  private static void canonical(DataOutputStream out, Object value) throws IOException {
    if (value instanceof Map) {
      out.writeByte('o');
      Map<?, ?> fields = (Map<?, ?>) value;
      out.writeInt(fields.size());
      for (Map.Entry<?, ?> field : fields.entrySet()) {
        canonical(out, field.getKey());
        canonical(out, field.getValue());
      }
    } else if (value instanceof List) {
      out.writeByte('a');
      out.writeInt(((List<?>) value).size());
      for (Object item : (List<?>) value) canonical(out, item);
    } else if (value instanceof Boolean) {
      out.writeByte('b');
      out.writeBoolean((Boolean) value);
    } else if (value instanceof Long) {
      out.writeByte('l');
      out.writeLong((Long) value);
    } else {
      out.writeByte('s');
      byte[] text = ((String) value).getBytes(StandardCharsets.UTF_8);
      out.writeInt(text.length);
      out.write(text);
    }
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> freeze(Map<String, Object> values) {
    Map<String, Object> copy = new LinkedHashMap<>();
    values.forEach((key, value) -> {
      Object frozen = value;
      if (value instanceof Map) {
        frozen = freeze((Map<String, Object>) value);
      } else if (value instanceof List) {
        frozen = ((List<?>) value).stream()
            .map(item -> item instanceof Map ? freeze((Map<String, Object>) item) : item)
            .collect(Collectors.toUnmodifiableList());
      }
      copy.put(key, frozen);
    });
    return Collections.unmodifiableMap(copy);
  }

  /**
   * Writes the fields in order.
   *
   * <p>A list of objects is a JSON array named after the key; in XML, each object is an element
   * named after the key without its trailing "s" (for example <code>selections</code> and
   * <code>selection</code>). Other lists are string arrays.
   */
  @SuppressWarnings("unchecked")
  private static void writeFields(OutputWriter out, Map<String, Object> fields) {
    fields.forEach((name, value) -> {
      if (value instanceof Map) {
        out.startObject(name);
        writeFields(out, (Map<String, Object>) value);
        out.endObject();
      } else if (value instanceof Boolean) out.field(name, (Boolean) value);
      else if (value instanceof Long) out.field(name, (Long) value);
      else if (isObjectList(value)) writeObjects(out, name, (List<Map<String, Object>>) value);
      else if (value instanceof List) out.field(name, (List<String>) value);
      else out.field(name, (String) value);
    });
  }

  private static boolean isObjectList(Object value) {
    return value instanceof List && !((List<?>) value).isEmpty() && ((List<?>) value).get(0) instanceof Map;
  }

  private static void writeObjects(OutputWriter out, String name, List<Map<String, Object>> objects) {
    String item = name.endsWith("s") ? name.substring(0, name.length() - 1) : name;
    out.startArray(name, OutputWriter.ContextOption.JSON_ONLY);
    for (Map<String, Object> object : objects) {
      out.startObject(item);
      writeFields(out, object);
      out.endObject();
    }
    out.endArray();
  }

}
