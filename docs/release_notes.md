---
layout: page
title: Release notes
---
# Release notes
* TOC
{:toc}

## 2.5
1. Built with and for Java 21. Support for Java 20 and below is dropped.
2. Removed `Serializable` from `Cell`, `Line` and `Document`.
3. Added proper generic type parameters throughout the codebase, eliminating raw type usage of `Cell`, `CellFactory`, `Format`, `SchemaCellFormat`, `Schema` and related classes.
4. Added `requires transitive java.xml` to module descriptor.
5. Eliminated all compiler warnings (raw types, unchecked casts, missing explicit constructors, non-serializable fields, module exports, this-escape, ambiguous overloads).
6. Fixed problem with line condition in combination with first-line-as-schema.
7. Fixed: Composing a `DECIMAL` cell without a pattern rounded the value to one decimal, e.g. `1234.56` was written as `1234.6`. All decimals are now kept.
8. Fixed: `TextParseConfig.setMaxCellCacheSize()` always set the cache size to at least 100. The value is now limited to the documented range 0-100, where 0 (or negative) disables the cache.
9. Performance improvements while parsing and composing:
    * Faster parsing of `LOCAL_DATE`, `LOCAL_TIME` and `LOCAL_DATE_TIME` cells with the default ISO format.
    * Faster parsing and composing of `DECIMAL` cells without pattern in locales that use `.` as decimal separator.
    * Faster splitting of CSV lines into cells, especially for quoted cells.
    * Less memory allocated per parsed line.
    * Each composed line is written to the `Writer` in one call instead of one or more calls per cell. If composing
      a line fails with an exception, nothing of that line is written.
10. Added `Line.getCellOrDefault(String, Cell)` that returns a cell without wrapping it in an `Optional`.
11. Fixed: Parsing `NaN` or infinity into a `DECIMAL` cell caused a `ClassCastException` instead of a cell parse error.
12. Fixed: `LineUtils.getDecimalCellValue()` threw `ClassCastException` for integer cells. Integer values are now converted without loss of precision.
13. Security: All xml parsing (`XmlParser`, `Xml2TextConverter`, loading of schemas and bean maps from xml) now rejects
    xml that contains a `DOCTYPE` declaration and no longer resolves external entities or loads external DTDs. This
    protects against XML external entity (XXE) attacks where a crafted xml could read local files or make network
    requests. Xml input that contains a `DOCTYPE` declaration is no longer accepted.
14. Security: `BeanFactoryDefault` no longer allows cell names that navigate through methods of `java.lang.Object`,
    such as `class.classLoader.xxx`. Note that `BeanFactoryDefault` still creates beans by using the line type as class
    name, so it should only be used when line types originate from a trusted source such as a schema.
15. Fixed: `XmlParser.parse()` and `XmlParser.parseForEach()` failed with a `NullPointerException` or truncated the cell
    value when the text of a cell contained entity references such as `&lt;` or `&amp;`.
16. Changed default cell cache while parsing: string and character cells are no longer cached by default, which makes 
    parsing of string cells faster. Other cell types still cache the last value, boolean cells 2 values. 
    `TextParseConfig.getMaxCellCacheSize()` returns `AUTOMATIC_CELL_CACHE_SIZE` (-1) if not set. A configured cache size 
    now applies to all cell types, so 0 disables the cache also for boolean and enum cells.
17. The package `org.jsapar.parse.xml` is now exported by the module so that `XmlParser` can be used by applications 
    that use Java modules.
18. Fixed: When parsing CSV with several line types that are selected by line conditions, a valid line that followed
    an empty line could be reported as not matching any line type, or be silently skipped if undefined line types
    were ignored.
19. Added [master and detail lines](advanced#master-and-detail-lines). A schema line can name its master line type with
    the new attribute `parent`, or `withParent()` in the builder. While parsing, detail lines are added to their
    master line, see `Line.getDetails()`, and only top level lines are passed on to the line consumer or stream. 
    Detail lines can be mapped to collection or map properties of beans with the new annotation `@JSaParDetail`,
    `withDetail()` in the bean map builder or a `<detail>` element in the bean map xml. When composing, detail lines 
    are written after their master line. New `TextParseConfig.setOnOrphanDetailLine()` controls what happens to a 
    detail line without master line. A master line that is omitted while parsing makes its detail lines orphans,
    while the detail lines of a line type with `ignoreread` are ignored too.
    Line manipulators are called for detail lines too, and `Line.removeDetailsIf()` removes detail lines.
20. Fixed: `TextComposer` wrote a trailing line separator when the last line was not written, for instance because
    its line type has `ignorewrite` or is not in the schema.
21. Added support for Java records when converting between text and beans, see 
    [records](bean_mapping#records). Record components are read with their accessor methods, and a record is created 
    with its canonical constructor when all cells and detail lines of the line have been assigned. Records can be 
    nested within records and beans, and the other way around. The `BeanComposer` now creates beans with a new 
    `BeanBuilder` returned by the new method `BeanFactory.createBeanBuilder()`, whose default implementation uses the 
    existing methods of the bean factory.
22. Fixed: When a cell was mapped to a property of a sub-property by annotations or other overrides, for instance cell
    `phone` to property `phone.number`, and there also was a property with the same name as the cell, creating the 
    bean map could fail with a `NullPointerException` or map the cell to the wrong property.
23. Fixed: When a bean could not be created, for instance because the class has no default constructor, and the error
    consumer did not throw an exception, `null` was passed to the bean consumer. The same happened for a line type
    without class when `onUndefinedLineType` was `ERROR` or `NONE`. The line is now skipped in both cases.
24. Fixed: Converting a numeric cell to a `char` or `Character` property failed with an argument type mismatch, and a
    text cell could not be converted to a `Character` property. Both now work, a text cell gives its first character.
25. Added `setBeanClass()` to `Text2BeanConverter` and `BeanComposer`. When set, a bean that is not of that class is 
    reported as an error and its line is skipped, instead of causing a `ClassCastException` in the bean consumer. See 
    [checking the class of the beans](bean_mapping#checking-the-class-of-the-beans).
26. Fixed: `Text2BeanConverter.stream()` did not use the error consumer of the converter for errors while creating 
    beans, so such errors were always thrown as exceptions.
27. Added `org.jsapar.parse.BatchingConsumer<T>` that collects items, for instance parsed lines or beans, into batches
    of a given size and passes each batch on as a `List<T>` to a downstream consumer, for instance to insert lines into
    a database in batches. See [handling lines in batches](basics#handling-lines-in-batches).
28. Added `org.jsapar.concurrent.ParallelConsumer<T>` that calls a downstream consumer from several threads in
    parallel, using a given executor and a given maximum number of parallel calls. Combined with the
    `BatchingConsumer`, batches of lines can be handled in parallel while parsing continues. See
    [handling lines in parallel](basics#handling-lines-in-parallel).

## 2.4
1. Built with and for Java 17. Support for Java 11 and below is dropped.
2. Added method `Cell.cloneWithName(String)` to make it easier to create a new copy of a cell with a different name without
knowing it's type.

## 2.3
### 2.3.5
* Fixed problem with subclasses when creating bean map from schema with overrides.
* Added support for assigning java.nio.file.Path property in a class from a string cell value.

### 2.3.4
* Changed Class.forName to use current thread class loader instead of default class loader

### 2.3.3
* Fixed problem with generics creating a bean map of multiple classes of different types.

### 2.3.2
* Fixed problem with Integer/Short/Float/Double null values caused NPE instead of mapping to EmptyCell

### 2.3.1
* Support for parsing and composing java.time.Instant

### 2.3.0
1. Built with and for Java 11. Support for Java 8 and below is dropped. 
2. Added methods to `TextParser` to get stream of lines while parsing. This makes parsing lazy, i.e. lines are pulled from the source `Reader` upon requested.
3. Added methods to `Text2BeanConverter` to get stream of beans while parsing. This makes parsing lazy, i.e. lines are pulled from the source `Reader` upon requested.
4. The return value of method `Cell.getValue()` is now undefined if the cell is empty and may return null.
5. When header line is used as schema, the cell names in that header line are now trimmed from leading and trailing whitespaces. This eliminates the hard detected error of having trailing white space characters on the first line.
6. Made it possible to specify a level label in the `@JSaParContainsCells` annotation.

## 2.2
### 2.2.0
There are two main focus areas of this release:
1. Improve composing performance, both for delimited and fixed width target. Also parsing performance
benefits from some of these changes.
2. Make it easier to create Schema and BeanMap objects in Java code.

These are the specific changes:
* Java generics has been added to the Schema base classes Schema and SchemaLine.
This may break existing code if you iterate lines or cells in schema.
If you encounter problem during upgrade, in most cases it is enough to add wild card type <?> to the Schema. E.g. Schema<?>.
* The event idiom has been replaced by the more modern Consumer concept from java functional. The parsers accepts a Consumer instead 
of a native event listener. The difference is that it reduces the need to create an event for each line that is parsed, instead 
a consumer method is called. All event based methods and classes are still present in this version but have been marked as deprecated and may be removed in some future version.      
* The SchemaCell now accepts a native org.jsapar.text.Format instead of the java.text.Format. The native Format interface 
wraps the java.text.Format and makes it possible to implement different parsing 
and format that does not conform to the java.text.Format contract.
* Schema variants and BeanMap can now more easily be built in Java code by using builders.
* Cell value conditions in the xml schema can now be created with `equals` on top of the existing `matches`. Using `equals` simply checks if the value is exactly equal to supplied value with an option to ignore case.
* If you set any other locale than en-US upon a schema or a schema cell, formatting and parsing of numbers will then use locale specific symbols also when not specifying any explicit pattern.
* Convert classes such as Text2TextConverter now supports that you supply a transformer Function<Line, List<Line>> that 
allows one line from the parser to split into several lines before forwarding to the composer during converting.
* ConvertTask class has been re-written with a new interface, constructed by static constructors that provides Consumer with the behavior instead of LineManipulator. 

## 2.1
### 2.1.1
* Fixed problem that insufficient-error was not signaled correctly as en error when parsing an "ignoreread" cell.
* Fixed problem converting to/from bean when bean class was annotated using lombok @Getter/@Setter and at the same time 
implementing an interface that imposed a getter or a setter.

### 2.1.0
* The default quote character for delimited files is now the double quote character (") and quoting is enabled by default.
 If you don't want quoting support, you need to actively switch it off. See [Quoted values](basics_schema#quoted-values) in documentation.
* Support for quote syntax RFC4180 which makes both the CSV parser and composer compliant to the RFC 4180 standard regarding quoting.
* Support for enum cell type and mapping between enum values and text representation. See chapter about [enum format](basics_schema#enum-format) in the article [Basics of Schema](basics_schema).
* Support for implied decimal format. See chapter about [implied decimal](basics_schema#implied-decimal) in the article [Basics of Schema](basics_schema).
* The command line utility is now capable of also transforming the output by using a XSLT file.
* Added class **ByLineTypeLineEventListener**. A convenience class that acts as a subscription hub for line parsed events.
* When converting to and from java beans, it is now possible to map schema line types and 
 cell names by using annotations in the target class instead of providing a bean map as an xml. 
* This version of the library requires at least Java 11 to build but the official binaries are still built for Java release 8.
* The following classes has moved to package `org.jsapar.bean` in order to make them visible externally when introducing modules: 
  * org.jsapar.parse.bean.BeanMap
  * org.jsapar.parse.bean.Xml2BeanMapBuilder
* The following classes has moved to package `org.jsapar.text` in order to make them visible externally when introducing modules: 
  * org.jsapar.parse.text.TextParseConfig
* Removed dependency to `java.beans` package since that imposed dependency to `java.desktop` module.
* Introduced schema cell properties that controls whether pad characters and leading spaces should be trimmed or not while parsing.
* For cells where pad character is something other than space, the default behavior is now to trim leading spaces. The behavior from previous version can be 
obtained by setting the schema cell property to not trim leading spaces. See documentation page [Basics of Schema](basics_schema). 
* Added some checks for null values in constructors thus finding errors during initialization instead of while parsing/composing.
* The interfaces LineEventListener and ErrorEventListener are now marked with annotation @FunctionalInterface. 

## 2.0
### 2.0.1
1. Performance improvements while parsing delimited (CSV) sources and fixed width sources where lines are separated. 
Performance of the parsing part should be improved by at least 50% in a normal scenario. Both CPU and memory impact has been significantly improved.
1. Default cell cache size while parsing is now 1 (instead of 10) since this has the best characteristics in a normal scenario. A single item sized cache could be implemented in a lot easier way leading to better performance.  
1. Changed behaviour when parsing quoted delimited sources. When a start quote is found but no end quote within 8kB of data, the parser now
tries again to parse the source but considers that particular cell as not being quoted.
1. It is now possible to configure maximum line length while parsing. Default is 8kB.
1. When using first line as schema while parsing CSV and the header line 
contains an empty cell, the cells of the body at that position will now 
be ignored while reading. Previously this generated an exception and parsing was aborted.
