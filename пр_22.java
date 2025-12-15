import jakarta.persistence.*;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.Set;


public class Main {

  @Entity
  @Table(name = "authors")
  public static class Author {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotBlank(message = "Имя автора не может быть пустым")
    @Size(min = 2, max = 60, message = "Имя автора должно быть 2..60 символов")
    @Column(nullable = false, length = 60)
    private String name;


    @OneToMany(mappedBy = "author", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<Book> books = new ArrayList<>();

    public Author() {}
    public Author(String name) { this.name = name; }

    public Long getId() { return id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public List<Book> getBooks() { return books; }

    public void addBook(Book book) {
      books.add(book);
      book.setAuthor(this);
    }

    public void removeBook(Book book) {
      books.remove(book);
      book.setAuthor(null);
    }

    @Override
    public String toString() {
      return "Author{id=" + id + ", name='" + name + "', books=" + books.size() + "}";
    }
  }

  @Entity
  @Table(name = "books")
  public static class Book {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotBlank(message = "Название книги не может быть пустым")
    @Size(min = 2, max = 120, message = "Название книги должно быть 2..120 символов")
    @Column(nullable = false, length = 120)
    private String title;

    @Min(value = 1, message = "Количество страниц должно быть >= 1")
    @Column(nullable = false)
    private int pages;


    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "author_id", nullable = false)
    private Author author;

    public Book() {}
    public Book(String title, int pages) {
      this.title = title;
      this.pages = pages;
    }

    public Long getId() { return id; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public int getPages() { return pages; }
    public void setPages(int pages) { this.pages = pages; }
    public Author getAuthor() { return author; }
    public void setAuthor(Author author) { this.author = author; }

    @Override
    public String toString() {
      return "Book{id=" + id + ", title='" + title + "', pages=" + pages + "}";
    }
  }

  public static void main(String[] args) {


    ValidatorFactory vf = Validation.buildDefaultValidatorFactory();
    Validator validator = vf.getValidator();

    Properties p = new Properties();
    p.put("jakarta.persistence.jdbc.driver", "org.h2.Driver");
    p.put("jakarta.persistence.jdbc.url", "jdbc:h2:mem:testdb;DB_CLOSE_DELAY=-1");
    p.put("jakarta.persistence.jdbc.user", "sa");
    p.put("jakarta.persistence.jdbc.password", "");

    p.put("hibernate.dialect", "org.hibernate.dialect.H2Dialect");
    p.put("hibernate.hbm2ddl.auto", "create-drop");
    p.put("hibernate.show_sql", "true");
    p.put("hibernate.format_sql", "true");


    EntityManagerFactory emf = new org.hibernate.jpa.HibernatePersistenceProvider()
        .createEntityManagerFactory("demo-unit", p);

    EntityManager em = emf.createEntityManager();

    try {
      System.out.println("\n=== CREATE (Author + Books) ===");
      em.getTransaction().begin();

      Author a1 = new Author("Тарас Шевченко");
      a1.addBook(new Book("Кобзар", 384));
      a1.addBook(new Book("Поэзии", 250));

      validateOrThrow(a1, validator);
      for (Book b : a1.getBooks()) validateOrThrow(b, validator);

      em.persist(a1); 
      em.getTransaction().commit();

      Long authorId = a1.getId();
      System.out.println("Saved: " + a1 + " (authorId=" + authorId + ")");

      System.out.println("\n=== READ (Books by authorId) ===");
      List<Book> books = em.createQuery(
              "select b from Main$Book b where b.author.id = :aid", Book.class)
          .setParameter("aid", authorId)
          .getResultList();

      for (Book b : books) {
        System.out.println("Book: " + b + " authorId=" + authorId);
      }

      System.out.println("\n=== READ (Author + связанные Books) ===");
      Author loaded = em.createQuery(
              "select a from Main$Author a left join fetch a.books where a.id = :id", Author.class)
          .setParameter("id", authorId)
          .getSingleResult();

      System.out.println("Author: " + loaded);
      for (Book b : loaded.getBooks()) System.out.println("  -> " + b);

      System.out.println("\n=== UPDATE (Book title) ===");
      em.getTransaction().begin();

      Book first = loaded.getBooks().get(0);
      first.setTitle("Кобзар (обновлённое издание)");
      validateOrThrow(first, validator);

      em.merge(first);
      em.getTransaction().commit();

      Book updated = em.find(Book.class, first.getId());
      System.out.println("Updated: " + updated);

      System.out.println("\n=== DELETE (одна книга через orphanRemoval) ===");
      em.getTransaction().begin();

      Author forRemove = em.createQuery(
              "select a from Main$Author a left join fetch a.books where a.id = :id", Author.class)
          .setParameter("id", authorId)
          .getSingleResult();

      Book toRemove = forRemove.getBooks().get(1);
      forRemove.removeBook(toRemove);  
      em.merge(forRemove);

      em.getTransaction().commit();

      Author afterRemove = em.createQuery(
              "select a from Main$Author a left join fetch a.books where a.id = :id", Author.class)
          .setParameter("id", authorId)
          .getSingleResult();

      System.out.println("After remove: " + afterRemove);
      for (Book b : afterRemove.getBooks()) System.out.println("  -> " + b);

      System.out.println("\n=== VALIDATION DEMO (ошибки) ===");
      try {
        Author bad = new Author("");       
        Book badBook = new Book("A", 0);   
        bad.addBook(badBook);

        validateOrThrow(bad, validator);
        validateOrThrow(badBook, validator);

        em.getTransaction().begin();
        em.persist(bad);
        em.getTransaction().commit();
      } catch (ConstraintViolationException e) {
        System.out.println("Ошибки валидации:");
        for (ConstraintViolation<?> v : e.getConstraintViolations()) {
          System.out.println(" - " + v.getPropertyPath() + ": " + v.getMessage());
        }
      }

      System.out.println("\n=== DELETE (Author) ===");
      em.getTransaction().begin();
      Author toDelete = em.find(Author.class, authorId);
      em.remove(toDelete); 
      em.getTransaction().commit();

      long authorsLeft = em.createQuery("select count(a) from Main$Author a", Long.class)
          .getSingleResult();
      System.out.println("Authors left: " + authorsLeft);

    } finally {
      em.close();
      emf.close();
      vf.close();
    }
  }

  private static void validateOrThrow(Object obj, Validator validator) {
    Set<ConstraintViolation<Object>> violations = validator.validate(obj);
    if (!violations.isEmpty()) {
      throw new ConstraintViolationException(violations);
    }
  }
}
