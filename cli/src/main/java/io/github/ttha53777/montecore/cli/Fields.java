package io.github.ttha53777.montecore.cli;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import tools.jackson.databind.JsonNode;

/** Reads the fields of one JSON object, and says where it is when something is wrong. */
final class Fields {

  private final JsonNode object;
  private final String place;

  /**
   * Checks the names of the fields. One that is not known is an error, because it may be a
   * misspelling of one that matters.
   *
   * @param place where the object is, to begin messages with
   */
  Fields(JsonNode object, String place, Set<String> known) throws InputException {
    this.object = object;
    this.place = place;
    requireObject(object, place);
    for (String name : object.propertyNames()) {
      if (!known.contains(name)) {
        throw problem("unknown field \"" + name + "\"");
      }
    }
  }

  static void requireObject(JsonNode node, String place) throws InputException {
    if (!node.isObject()) {
      throw new InputException(place + ": expected an object in braces");
    }
  }

  InputException problem(String message) {
    return new InputException(place + ": " + message);
  }

  boolean has(String name) {
    return object.has(name);
  }

  double number(String name) throws InputException {
    return number(required(name), name);
  }

  double number(String name, double defaultValue) throws InputException {
    return has(name) ? number(name) : defaultValue;
  }

  private double number(JsonNode node, String name) throws InputException {
    if (!node.isNumber() || !Double.isFinite(node.doubleValue())) {
      throw problem(name + " must be a number, not " + node);
    }
    return node.doubleValue();
  }

  String text(String name) throws InputException {
    JsonNode node = required(name);
    if (!node.isString() || node.stringValue().isBlank()) {
      throw problem(name + " must be text, not " + node);
    }
    return node.stringValue();
  }

  LocalDate date(String name) throws InputException {
    String text = text(name);
    try {
      return LocalDate.parse(text);
    } catch (DateTimeException e) {
      throw problem(name + " must be a date such as 2026-01-31, not \"" + text + "\"");
    }
  }

  List<JsonNode> list(String name) throws InputException {
    return list(required(name), name);
  }

  private List<JsonNode> list(JsonNode node, String name) throws InputException {
    if (!node.isArray()) {
      throw problem(name + " must be a list in square brackets");
    }
    return List.copyOf(node.values());
  }

  double[][] matrix(String name) throws InputException {
    List<double[]> rows = new ArrayList<>();
    for (JsonNode row : list(name)) {
      List<JsonNode> cells = list(row, "each row of " + name);
      double[] numbers = new double[cells.size()];
      for (int i = 0; i < numbers.length; i++) {
        numbers[i] = number(cells.get(i), "each value of " + name);
      }
      rows.add(numbers);
    }
    return rows.toArray(double[][]::new);
  }

  JsonNode required(String name) throws InputException {
    JsonNode node = object.get(name);
    if (node == null) {
      throw problem(name + " is missing");
    }
    return node;
  }
}
