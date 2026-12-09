# Práctica 5 · Chuletas (referencia rápida)

## docker-dev

```bash
make up | infra | apps | down | clean           # levantar, solo infra, solo apps, parar, borrar datos
make restart [svc...]                           # reconstruir y recrear
make ps | logs [svc...]                         # estado, logs
make topics | groups | consume TOPIC=x          # Kafka
make sql-orders | sql-inventory                 # SQL*Plus
make test | smoke                               # pruebas Java, punta a punta
docker compose stop|start <svc>                 # simular caídas
```

| URL | Qué |
|---|---|
| http://localhost:5173 | Tienda |
| http://localhost:8080/graphiql | GraphiQL |
| http://localhost:8090 | Kafka UI |
| http://localhost:808{1,2,3}/actuator/health | Salud de cada servicio |

## Spring Boot

```java
@SpringBootApplication @ConfigurationPropertiesScan @EnableScheduling
@RestController @RequestMapping("/api/x")          @Service  @Repository  @Component  @Configuration + @Bean
@GetMapping("/{id}") @PostMapping                   @PathVariable  @RequestParam  @RequestBody  @Valid
ResponseEntity.created(uri).body(dto)               ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, msg)
@RestControllerAdvice + @ExceptionHandler(X.class)  extends ResponseEntityExceptionHandler
@ConfigurationProperties("app.x") record XProps(...)
@Transactional  @Transactional(readOnly = true)
@Scheduled(fixedDelayString = "${app.x.ms}")
```

```java
// JdbcClient
jdbc.sql("SELECT ... WHERE sku IN (:skus)").param("skus", list).query(Product.class).list();
jdbc.sql("UPDATE ... WHERE id = :id").param("id", id).update();

// SimpleJdbcCall
new SimpleJdbcCall(ds).withCatalogName("PKG").withProcedureName("PROC");           // .execute(params) → Map
new SimpleJdbcCall(ds).withCatalogName("PKG").withFunctionName("FN")
    .withoutProcedureColumnMetaDataAccess()
    .declareParameters(new SqlOutParameter("RETURN", Types.NUMERIC), new SqlParameter("P_X", Types.VARCHAR));
new SqlOutParameter("RETURN", Types.REF_CURSOR, new DataClassRowMapper<>(Row.class));

// RestClient
rest.get().uri(u -> u.path("/api/x").queryParam("sku", skus).build()).retrieve().body(new ParameterizedTypeReference<List<X>>() {});

// JPA
interface R extends JpaRepository<E, Long> { @EntityGraph(attributePaths = "items") List<E> findByEmailOrderByCreatedAtDesc(String e); }
```

```java
// Pruebas
@WebMvcTest(C.class) + @Autowired MockMvcTester mvc + @MockitoBean Dep dep
assertThat(mvc.get().uri("/x")).hasStatus(HttpStatus.NOT_FOUND).bodyJson().extractingPath("$.detail").isEqualTo("...");
@ExtendWith(MockitoExtension.class) + @Mock + given(...).willReturn(...) + verify(m, never()).x()
@GraphQlTest(C.class) + GraphQlTester graphQl.document("...").execute().path("a.b").entity(String.class).isEqualTo("x")
```

## PL/SQL

```sql
DECLARE  v t.col%TYPE;  r t%ROWTYPE;  c CONSTANT NUMBER := 1;
BEGIN    SELECT col INTO v FROM t WHERE id = 1;          -- NO_DATA_FOUND / TOO_MANY_ROWS
         IF a THEN .. ELSIF b THEN .. ELSE .. END IF;
         FOR i IN 1 .. 10 LOOP .. END LOOP;
         FOR row IN (SELECT ...) LOOP .. END LOOP;
         UPDATE ...; IF SQL%ROWCOUNT = 0 THEN .. END IF;
EXCEPTION WHEN NO_DATA_FOUND THEN ..  WHEN DUP_VAL_ON_INDEX THEN ..  WHEN OTHERS THEN ROLLBACK TO sp; RAISE;
END;
/
```

```sql
TYPE t_line  IS RECORD (sku VARCHAR2(20), qty NUMBER);
TYPE t_lines IS TABLE OF t_line;                        -- lista
TYPE t_map   IS TABLE OF NUMBER INDEX BY VARCHAR2(20);  -- mapa
SELECT ... BULK COLLECT INTO l_lines FROM ...;
FORALL i IN 1 .. l_lines.COUNT INSERT INTO ... VALUES (l_lines(i).sku, ...);

RAISE_APPLICATION_ERROR(-20001, 'mensaje');             -- -20000..-20999
SAVEPOINT sp;  ROLLBACK TO sp;
SELECT ... FOR UPDATE [NOWAIT | WAIT n | SKIP LOCKED];
INSERT ... RETURNING id INTO l_id;

OPEN l_cursor FOR SELECT ...; RETURN l_cursor;          -- SYS_REFCURSOR
```

```sql
JSON_TABLE(doc, '$[*]' COLUMNS (sku VARCHAR2(20) PATH '$.sku', qty NUMBER PATH '$.quantity'))
JSON_OBJECT('k' VALUE v, 'arr' VALUE (SELECT JSON_ARRAYAGG(... ORDER BY x RETURNING CLOB) ...) FORMAT JSON RETURNING CLOB)
JSON_VALUE(doc, '$.a' RETURNING NUMBER)   JSON_QUERY(doc, '$.items')   col CHECK (col IS JSON)
```

```sql
-- Diagnóstico
SET SERVEROUTPUT ON   SHOW ERRORS PACKAGE BODY pkg
SELECT object_name, object_type, status FROM user_objects;
SELECT * FROM user_errors WHERE name = 'PKG';
VARIABLE rc REFCURSOR   EXEC :rc := pkg.fn(7);   PRINT rc
```

## Kafka

```bash
kafka-topics.sh --bootstrap-server kafka:19092 --list | --describe --topic t | --create --topic t --partitions 3 --replication-factor 1
kafka-console-producer.sh --topic t --property parse.key=true --property key.separator=:
kafka-console-consumer.sh --topic t --from-beginning --group g --property print.key=true --property print.partition=true --property print.offset=true
kafka-consumer-groups.sh --describe --group g | --reset-offsets --to-earliest --topic t --execute
```

```yaml
spring.kafka:
  producer.acks: all
  consumer: { group-id: x, auto-offset-reset: earliest }
  listener: { ack-mode: record, concurrency: 3 }
```

```java
@Bean RecordMessageConverter c(JsonMapper m) { return new StringJacksonJsonMessageConverter(m); }
@Bean DefaultErrorHandler h(KafkaTemplate<String, String> t) {
  var r = new DeadLetterPublishingRecoverer(t, (rec, ex) -> new TopicPartition(rec.topic() + "-dlt", rec.partition()));
  var handler = new DefaultErrorHandler(r, new FixedBackOff(1000L, 3));   // o ExponentialBackOff
  handler.addNotRetryableExceptions(X.class);
  return handler;
}
kafka.send(topic, key, json).get(10, TimeUnit.SECONDS);
@KafkaListener(topics = "${app.topics.x}", groupId = "g") void on(Event e, @Header(KafkaHeaders.RECEIVED_PARTITION) int p)
```

| Regla | |
|---|---|
| Orden | Solo por partición; misma clave → misma partición |
| Grupo | Una partición → un consumidor del grupo; grupos distintos → todos reciben todo |
| Entrega | Commit tras procesar = al menos una vez → consumidores idempotentes |

## GraphQL

```graphql
type Query { x(id: ID!): X  xs(filter: String): [X!]! }
type Mutation { doIt(input: In!): X! }
type Subscription { changed(id: ID): Ev! }
input In { a: String! }   enum E { A B }   "descripción"   campo: T @deprecated(reason: "...")

query Q($id: ID!) { a: x(id: $id) { ...F } }   fragment F on X { id name }   @include(if: $b)
```

```java
@Controller
@QueryMapping List<X> xs(@Argument String filter)
@MutationMapping X doIt(@Argument In input)
@SchemaMapping(typeName = "X", field = "calc") T calc(X parent)
@BatchMapping(typeName = "Item", field = "product") Map<Item, Product> product(List<Item> items)
@SubscriptionMapping Flux<Ev> changed(@Argument Long id)
Sinks.many().multicast().directBestEffort()   sink.tryEmitNext(e)   sink.asFlux()
class R extends DataFetcherExceptionResolverAdapter { resolveToSingleError(ex, env) → GraphqlErrorBuilder.newError(env).errorType(ErrorType.BAD_REQUEST)... }
```

```yaml
spring.graphql: { http.path: /graphql, websocket.path: /graphql, graphiql.enabled: true, cors.allowed-origins: http://localhost:5173 }
```

## React + Apollo

```tsx
const [v, setV] = useState(() => inicial)        setV(prev => prev + 1)
useEffect(() => { ...; return () => limpieza }, [deps])
const memo = useMemo(() => calculo(data), [data])
const [state, dispatch] = useReducer(reducer, arg, init)
const Ctx = createContext<T | null>(null)   const v = useContext(Ctx)
function useX() { const c = useContext(Ctx); if (!c) throw new Error('...'); return c }

<Routes><Route element={<Layout />}><Route index element={<A />} /><Route path="x/:id" element={<B />} /></Route></Routes>
<Outlet />  <NavLink to="/" end>  const { id } = useParams()  const navigate = useNavigate()

const { data, loading, error, refetch, startPolling, stopPolling } = useQuery<T>(Q, { variables, fetchPolicy: 'cache-and-network', pollInterval: 2000 })
const [run, { loading, error }] = useMutation<T>(M, { refetchQueries: [{ query: Q, variables }] })
useSubscription<T>(S, { variables, onData: ({ data }) => ... })
new InMemoryCache({ typePolicies: { Product: { keyFields: ['sku'] } } })
ApolloLink.split(({ operationType }) => operationType === OperationTypeNode.SUBSCRIPTION, wsLink, httpLink)
CombinedGraphQLErrors.is(error)
```

| Duda | Respuesta corta |
|---|---|
| ¿Estado o derivado? | Si se puede calcular, no es estado |
| ¿Dónde vive el estado? | Lo más abajo posible; servidor → Apollo; cliente compartido → Context |
| ¿Efecto? | Solo para sincronizar con algo externo, con limpieza |
| ¿Suscripción sola? | Nunca: estado actual + cambios + reconciliación |

---

⬅️ [Preguntas de entrevista](04-preguntas-de-entrevista.md) · 🏠 [Índice](../README.md)
