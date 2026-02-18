import java.io.*;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

public class LibraryBookTracker {

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    private static class LoadResult {
        List<Book> books = new ArrayList<>();
        int validRecords = 0;
        int errors = 0;
    }

    public static void main(String[] args) {
        int validRecords = 0;
        int errors = 0;
        int searchResults = 0;
        int booksAdded = 0;

        Path catalogPath = null;
        Path errorsLogPath = null;

        try {
            
            if (args.length < 2) {
                throw new InsufficientArgumentsException("Fewer than two command-line arguments (args.length < 2).");
            }

            String catalogArg = args[0];
            String opArg = args[1];

            if (!catalogArg.endsWith(".txt")) {
                throw new InvalidFileNameException("First argument does not end with .txt: " + catalogArg);
            }

            catalogPath = Paths.get(catalogArg).toAbsolutePath();
            Path parent = catalogPath.getParent();
            if (parent != null) Files.createDirectories(parent);
            if (!Files.exists(catalogPath)) Files.createFile(catalogPath);

            errorsLogPath = (parent == null) ? Paths.get("errors.log") : parent.resolve("errors.log");

            
            LoadResult load = loadCatalog(catalogPath, errorsLogPath);
            List<Book> books = load.books;
            validRecords = load.validRecords;
            errors = load.errors;

            
            if (is13DigitISBN(opArg)) {
                
                List<Book> matches = findByIsbn(books, opArg);
                if (matches.size() > 1) {
                    throw new DuplicateISBNException("More than one book with ISBN: " + opArg);
                }

                printHeader();
                if (matches.size() == 1) {
                    printBook(matches.get(0));
                    searchResults = 1;
                } else {
                    searchResults = 0;
                }

            } else if (looksLikeNewRecord(opArg)) {
                
                try {
                    Book newBook = parseAndValidateBook(opArg);
                    books.add(newBook);

                    
                    books.sort(Comparator.comparing(b -> b.getTitle().toLowerCase()));

                    
                    writeCatalog(catalogPath, books);

                    printHeader();
                    printBook(newBook);

                    booksAdded = 1;

                } catch (BookCatalogException ex) {
                    errors++;
                    logInvalidOperation(errorsLogPath, opArg, ex);
                }

            } else {
                
                String keyword = opArg.toLowerCase();
                List<Book> matches = new ArrayList<>();
                for (Book b : books) {
                    if (b.getTitle().toLowerCase().contains(keyword)) {
                        matches.add(b);
                    }
                }

                printHeader();
                for (Book b : matches) {
                    printBook(b);
                }
                searchResults = matches.size();
            }

            
            System.out.println();
            System.out.println("Number of valid records processed from the catalog file: " + validRecords);
            System.out.println("Number of search results: " + searchResults);
            System.out.println("Number of books added: " + booksAdded);
            System.out.println("Number of errors encountered: " + errors);

        } catch (BookCatalogException ex) {
        
        
            errors++;
            System.out.println("ERROR: " + ex.getClass().getSimpleName() + ": " + ex.getMessage());

            
            if (errorsLogPath != null && args.length >= 2) {
                logInvalidOperation(errorsLogPath, args[1], ex);
            }

            System.out.println();
            System.out.println("Number of valid records processed from the catalog file: " + validRecords);
            System.out.println("Number of search results: " + searchResults);
            System.out.println("Number of books added: " + booksAdded);
            System.out.println("Number of errors encountered: " + errors);

        } catch (IOException io) {
            System.out.println("ERROR: IOException: " + io.getMessage());
        } finally {
            
            System.out.println("Thank you for using the Library Book Tracker.");
        }
    }

    

    private static LoadResult loadCatalog(Path catalogPath, Path errorsLogPath) throws IOException {
        LoadResult res = new LoadResult();
        try (BufferedReader br = Files.newBufferedReader(catalogPath)) {
            String line;
            while ((line = br.readLine()) != null) {
                String raw = line;
                if (raw.trim().isEmpty()) continue;

                try {
                    Book b = parseAndValidateBook(raw);
                    res.books.add(b);
                    res.validRecords++;
                } catch (BookCatalogException ex) {
                    res.errors++;
                    logInvalidLine(errorsLogPath, raw, ex);
                }
            }
        }
        
        res.books.sort(Comparator.comparing(b -> b.getTitle().toLowerCase()));
        return res;
    }

    private static void writeCatalog(Path catalogPath, List<Book> books) throws IOException {
        try (BufferedWriter bw = Files.newBufferedWriter(catalogPath)) {
            for (Book b : books) {
                bw.write(b.toCatalogLine());
                bw.newLine();
            }
        }
    }

    private static Book parseAndValidateBook(String line) throws BookCatalogException {
        String[] parts = line.split(":", -1); // keep empty fields
        if (parts.length != 4) {
            throw new MalformedBookEntryException("Book entry must have exactly 4 fields separated by ':'");
        }

        String title = parts[0].trim();
        String author = parts[1].trim();
        String isbn = parts[2].trim();
        String copiesStr = parts[3].trim();

        if (title.isEmpty()) {
            throw new MalformedBookEntryException("Title is empty");
        }
        if (author.isEmpty()) {
            throw new MalformedBookEntryException("Author is empty");
        }
        if (!is13DigitISBN(isbn)) {
            throw new InvalidISBNException("ISBN is not exactly 13 digits or contains non-numeric characters");
        }

        int copies;
        try {
            copies = Integer.parseInt(copiesStr);
        } catch (NumberFormatException nfe) {
            throw new MalformedBookEntryException("Copies is not an integer");
        }
        if (copies <= 0) {
            throw new MalformedBookEntryException("Copies must be greater than 0");
        }

        return new Book(title, author, isbn, copies);
    }

    private static boolean is13DigitISBN(String s) {
        return s != null && s.matches("\\d{13}");
    }

    private static boolean looksLikeNewRecord(String s) {
        if (s == null) return false;
        
        int count = 0;
        for (char c : s.toCharArray()) if (c == ':') count++;
        return count == 3;
    }

    private static List<Book> findByIsbn(List<Book> books, String isbn) {
        List<Book> matches = new ArrayList<>();


for (Book b : books) {
            if (b.getIsbn().equals(isbn)) matches.add(b);
        }
        return matches;
    }

    private static void printHeader() {
        System.out.printf("%-30s %-20s %-15s %5s%n", "Title", "Author", "ISBN", "Copies");
    }

    private static void printBook(Book b) {
        System.out.printf("%-30s %-20s %-15s %5d%n",
                b.getTitle(), b.getAuthor(), b.getIsbn(), b.getCopies());
    }

    private static void logInvalidLine(Path errorsLogPath, String badLine, Exception ex) {
        String ts = LocalDateTime.now().format(TS);
        String msg = "[" + ts + "] INVALID LINE: \"" + badLine + "\" - "
                + ex.getClass().getSimpleName() + ": " + ex.getMessage();
        appendLog(errorsLogPath, msg);
    }

    private static void logInvalidOperation(Path errorsLogPath, String badOp, Exception ex) {
        String ts = LocalDateTime.now().format(TS);
        String msg = "[" + ts + "] INVALID OPERATION: \"" + badOp + "\" - "
                + ex.getClass().getSimpleName() + ": " + ex.getMessage();
        appendLog(errorsLogPath, msg);
    }

    private static void appendLog(Path errorsLogPath, String line) {
        try {
            Files.createDirectories(errorsLogPath.toAbsolutePath().getParent());
        } catch (Exception ignored) {
        }
        try (BufferedWriter bw = new BufferedWriter(new FileWriter(errorsLogPath.toFile(), true))) {
            bw.write(line);
            bw.newLine();
        } catch (IOException ignored) {
        }
    }
}

