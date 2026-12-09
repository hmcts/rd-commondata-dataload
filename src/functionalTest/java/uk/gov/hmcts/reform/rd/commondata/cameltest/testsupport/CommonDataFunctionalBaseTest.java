package uk.gov.hmcts.reform.rd.commondata.cameltest.testsupport;

import org.apache.camel.CamelContext;
import org.hamcrest.MatcherAssert;
import org.hamcrest.text.MatchesPattern;
import org.javatuples.Pair;
import org.javatuples.Quartet;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.batch.test.JobOperatorTestUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.test.context.TestContextManager;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import uk.gov.hmcts.reform.data.ingestion.DataIngestionLibraryRunner;
import uk.gov.hmcts.reform.data.ingestion.camel.processor.ArchiveFileProcessor;
import uk.gov.hmcts.reform.data.ingestion.camel.processor.ExceptionProcessor;
import uk.gov.hmcts.reform.data.ingestion.camel.route.DataLoadRoute;
import uk.gov.hmcts.reform.data.ingestion.camel.service.AuditServiceImpl;
import uk.gov.hmcts.reform.data.ingestion.camel.service.IEmailService;
import uk.gov.hmcts.reform.data.ingestion.camel.util.DataLoadUtil;
import uk.gov.hmcts.reform.rd.commondata.camel.binder.Categories;
import uk.gov.hmcts.reform.rd.commondata.camel.binder.FlagService;
import uk.gov.hmcts.reform.rd.commondata.camel.task.CommonDataCaseLinkingRouteTask;
import uk.gov.hmcts.reform.rd.commondata.camel.task.CommonDataCategoriesRouteTask;
import uk.gov.hmcts.reform.rd.commondata.camel.task.CommonDataFlagDetailsRouteTask;
import uk.gov.hmcts.reform.rd.commondata.camel.task.CommonDataFlagServiceRouteTask;
import uk.gov.hmcts.reform.rd.commondata.camel.task.CommonDataOtherCategoriesRouteTask;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.jdbc.core.BeanPropertyRowMapper.newInstance;

@ExtendWith(SpringExtension.class)
public abstract class CommonDataFunctionalBaseTest {

    @Autowired
    protected CamelContext camelContext;

    @Autowired
    @Qualifier("springJdbcTemplate")
    protected JdbcTemplate jdbcTemplate;

    @Autowired
    protected DataLoadRoute parentRoute;

    @Value("${archival-cred}")
    protected String archivalCred;

    @Value("${flag-service-select-sql}")
    protected String flagServiceSelectData;

    @Value("${list-of-values-select-sql}")
    protected String listOfValuesSelectData;

    @Value("${flag-details-select-sql}")
    protected String flagDetailsSelectData;

    @Value("${audit-enable}")
    protected Boolean auditEnable;

    @Autowired
    protected DataLoadUtil dataLoadUtil;

    @Autowired
    protected ExceptionProcessor exceptionProcessor;

    @Autowired
    protected IEmailService emailService;

    @Autowired
    protected JobOperatorTestUtils jobOperatorTestUtils;

    @Value("${exception-select-query}")
    protected String exceptionQuery;

    @Value("${exception-records-select-query}")
    protected String exceptionRecordsQuery;

    @Value("${ordered-exception-select-query}")
    protected String orderedExceptionQuery;

    @Value("${select-dataload-scheduler}")
    protected String auditSchedulerQuery;

    @Autowired
    protected CommonDataBlobSupport commonDataBlobSupport;

    @Autowired
    protected DataIngestionLibraryRunner dataIngestionLibraryRunner;

    @Autowired
    protected AuditServiceImpl auditService;

    @Autowired
    protected ArchiveFileProcessor archiveFileProcessor;

    @Autowired
    protected CommonDataFlagServiceRouteTask commonDataFlagServiceRouteTask;

    @Autowired
    protected CommonDataCategoriesRouteTask commonDataCategoriesRouteTask;

    @Autowired
    protected CommonDataCaseLinkingRouteTask commonDataCaseLinkingRouteTask;

    @Autowired
    protected CommonDataOtherCategoriesRouteTask commonDataOtherCategoriesRouteTask;


    @Autowired
    protected CommonDataFlagDetailsRouteTask commonDataFlagDetailsRouteTask;


    public static final String UPLOAD_FLAG_SERVICE_FILE_NAME = "FlagService-test.csv";

    public static final String UPLOAD_LIST_OF_VALUES_FILE_NAME = "ListOfValues-test.csv";

    // Must match route file-name / blobName in application-functional.yml
    public static final String UPLOAD_CASE_LINKING_FILE_NAME = "CaseLinkingReasons-test.csv";

    public static final String UPLOAD_FLAG_DETAILS_FILE_NAME = "FlagDetails-test.csv";


    public static final String UPLOAD_OTHER_CATEGORIES_FILE_NAME = "OtherCategories-test.csv";

    /**
     * Full batch job reads every route blob. Leftover files from another suite pollute
     * shared list_of_values / audit / exception assertions on preview AKS.
     */
    protected void deleteAllUploadedTestBlobs() throws Exception {
        commonDataBlobSupport.deleteBlob(UPLOAD_FLAG_DETAILS_FILE_NAME);
        commonDataBlobSupport.deleteBlob(UPLOAD_FLAG_SERVICE_FILE_NAME);
        commonDataBlobSupport.deleteBlob(UPLOAD_LIST_OF_VALUES_FILE_NAME);
        commonDataBlobSupport.deleteBlob(UPLOAD_CASE_LINKING_FILE_NAME);
        commonDataBlobSupport.deleteBlob(UPLOAD_OTHER_CATEGORIES_FILE_NAME);
        // Legacy name used before CaseLinkingReasons-test.csv alignment
        commonDataBlobSupport.deleteBlob("CaseLinking-test.csv");
    }

    @BeforeEach
    public void setUpSpringContext() throws Exception {
        new TestContextManager(getClass()).prepareTestInstance(this);
        TestContextManager testContextManager = new TestContextManager(getClass());
        testContextManager.prepareTestInstance(this);
        SpringStarter.getInstance().init(testContextManager);
    }

    @BeforeAll
    public static void beforeAll() {
        if ("preview".equalsIgnoreCase(System.getenv("execution_environment"))) {
            System.setProperty("azure.storage.account-key", System.getenv("BLOB_ACCOUNT_KEY"));
            System.setProperty("azure.storage.account-name", System.getenv("BLOB_ACCOUNT_NAME"));
        } else {
            System.setProperty("azure.storage.account-key", System.getenv("ACCOUNT_KEY"));
            System.setProperty("azure.storage.account-name", System.getenv("ACCOUNT_NAME"));
        }
        System.setProperty("azure.storage.container-name", "rd-common-data");
    }

    protected void validateFlagServiceFile(JdbcTemplate jdbcTemplate, String serviceSql,
                                           List<FlagService> exceptedResult, int size) {
        var rowMapper = newInstance(FlagService.class);
        var flagServices = jdbcTemplate.query(serviceSql, rowMapper);
        assertEquals(size, flagServices.size());
        assertEquals(exceptedResult, flagServices);
    }

    protected void validateListOfValuesFile(JdbcTemplate jdbcTemplate, String serviceSql,
                                            List<Categories> exceptedResult, int size) {
        RowMapper<Categories> rowMapper = (rs, rowNum) -> {
            Categories categories = new Categories();
            categories.setActive(rs.getString("active"));
            categories.setCategoryKey(rs.getString("categorykey"));
            categories.setHintTextEN(rs.getString("hinttext_en"));
            categories.setHintTextCY(rs.getString("hinttext_cy"));
            categories.setKey(rs.getString("key"));
            categories.setValueCY(rs.getString("value_cy"));
            categories.setValueEN(rs.getString("value_en"));
            categories.setLovOrder(rs.getString("lov_order"));
            categories.setServiceId(rs.getString("serviceid"));
            categories.setParentCategory(rs.getString("parentcategory"));
            categories.setParentKey(rs.getString("parentkey"));
            return categories;
        };
        var listOfValues = jdbcTemplate.query(serviceSql, rowMapper);
        assertEquals(size, listOfValues.size());
        assertEquals(exceptedResult, listOfValues);
    }

    protected void validateListOfValuesFileWithExternalReference(JdbcTemplate jdbcTemplate, String serviceSql,
                                            List<Categories> exceptedResult, int size) {
        RowMapper<Categories> rowMapper = (rs, rowNum) -> {
            Categories categories = new Categories();
            categories.setActive(rs.getString("active"));
            categories.setCategoryKey(rs.getString("categorykey"));
            categories.setHintTextEN(rs.getString("hinttext_en"));
            categories.setHintTextCY(rs.getString("hinttext_cy"));
            categories.setKey(rs.getString("key"));
            categories.setValueCY(rs.getString("value_cy"));
            categories.setValueEN(rs.getString("value_en"));
            categories.setLovOrder(rs.getString("lov_order"));
            categories.setServiceId(rs.getString("serviceid"));
            categories.setParentCategory(rs.getString("parentcategory"));
            categories.setParentKey(rs.getString("parentkey"));
            categories.setExternalReferenceType(rs.getString("external_reference_type"));
            categories.setExternalReference(rs.getString("external_reference"));
            return categories;
        };
        var listOfValues = jdbcTemplate.query(serviceSql, rowMapper);
        assertEquals(size, listOfValues.size());
        assertEquals(exceptedResult, listOfValues);
    }

    protected void validateFlagServiceFileAudit(JdbcTemplate jdbcTemplate,
                                                String auditSchedulerQuery, String status, String fileName) {
        var result = jdbcTemplate.queryForList(auditSchedulerQuery);
        assertEquals(5, result.size());
        Optional<Map<String, Object>> auditEntry =
            result.stream().filter(audit -> audit.containsValue(fileName)).findFirst();
        assertTrue(auditEntry.isPresent());
        auditEntry.ifPresent(audit -> assertEquals(status, audit.get("status")));
    }

    @SuppressWarnings("unchecked")
    protected void validateFlagServiceFileJsrException(JdbcTemplate jdbcTemplate,
                                                       String exceptionQuery, int size, String tableName,
                                                       Quartet<String, String, String, Long>... quartets) {
        var result = jdbcTemplate.queryForList(exceptionQuery);
        assertEquals(result.size(), size);

        List<Map<String, Object>> actualResult = result.stream()
            .filter(exception -> exception.containsValue(tableName))
            .collect(Collectors.toUnmodifiableList());
        int numberOfMatchingErrors = 0;
        for (Map<String, Object> currResult : actualResult) {
            for (Quartet<String, String, String, Long> quartet : quartets) {
                if (quartet.getValue1().equals(currResult.get("error_description"))) {
                    numberOfMatchingErrors++;
                    assertEquals(quartet.getValue0(), currResult.get("field_in_error"));
                    assertEquals(quartet.getValue2(), currResult.get("key"));
                    assertEquals(quartet.getValue3(), currResult.get("row_id"));
                }
            }
        }
        assertEquals(numberOfMatchingErrors, quartets.length);
    }

    @SuppressWarnings("unchecked")
    protected void validateFlagServiceFileException(JdbcTemplate jdbcTemplate,
                                                    String exceptionQuery,
                                                    Pair<String, String> pair) {
        var result = jdbcTemplate.queryForList(exceptionQuery);

        String errorDescription = result.stream().map(a -> a.get("error_description").toString())
            .filter(e -> e.startsWith("FlagService-test.csv")).findFirst().get();
        MatcherAssert.assertThat(errorDescription,MatchesPattern.matchesPattern(pair.getValue1()));


    }


    protected void validateFlagServiceFileException(JdbcTemplate jdbcTemplate,
                                                    String exceptionQuery,
                                                    Pair<String, String> pair,
                                                    int index) {
        // Full job writes one exception per missing/failed route. Absolute indexes shift when
        // sibling blobs are cleaned; prefer the historical index, then fall back to content match.
        var result = jdbcTemplate.queryForList(exceptionQuery);
        if (index >= 0 && index < result.size()) {
            Object description = result.get(index).get("error_description");
            if (description != null && description.toString().contains(pair.getValue1())) {
                return;
            }
        }
        boolean found = result.stream()
            .map(row -> row.get("error_description"))
            .filter(desc -> desc != null)
            .map(Object::toString)
            .anyMatch(desc -> desc.contains(pair.getValue1()));
        assertTrue(
            found,
            () -> "Expected exception containing '" + pair.getValue1() + "' but was: " + result
        );
    }

}
