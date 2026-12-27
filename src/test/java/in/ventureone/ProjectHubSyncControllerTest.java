package in.ventureone;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ProjectHubSyncControllerTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void rejectsMissingOrWrongIntegrationKey() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ProjectHubSyncController controller =
            new ProjectHubSyncController(jdbc, mapper, "a".repeat(40));

        var response = controller.sync("wrong-key", mapper.readTree("""
            {"projects":[{"id":"p1","name":"Project","status":"planning","progress":0}]}
            """));

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        verifyNoInteractions(jdbc);
    }

    @Test
    void rejectsInvalidProjectWithoutWriting() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ProjectHubSyncController controller =
            new ProjectHubSyncController(jdbc, mapper, "a".repeat(40));

        var response = controller.sync("a".repeat(40), mapper.readTree("""
            {"projects":[{"id":"p1","name":"Project","status":"planning","progress":101}]}
            """));

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        verifyNoInteractions(jdbc);
    }

    @Test
    void acceptsValidProjectAndWritesPortfolioRecord() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ProjectHubSyncController controller =
            new ProjectHubSyncController(jdbc, mapper, "a".repeat(40));

        var response = controller.sync("a".repeat(40), mapper.readTree("""
            {"projects":[{"id":"p1","name":"Bottle World","status":"planning","progress":0,
              "github_url":"https://github.com/arpitsaxena94/bottle_world","tasks":[]}]}
            """));

        assertEquals(HttpStatus.OK, response.getStatusCode());
        verify(jdbc, times(1)).update(anyString(), any(Object[].class));
    }

    @Test
    void rejectsDuplicateIdsInOneBatch() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ProjectHubSyncController controller =
            new ProjectHubSyncController(jdbc, mapper, "a".repeat(40));

        var response = controller.sync("a".repeat(40), mapper.readTree("""
            {"projects":[
              {"id":"p1","name":"One","status":"planning","progress":0},
              {"id":"p1","name":"Duplicate","status":"planning","progress":0}
            ]}
            """));

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        verifyNoInteractions(jdbc);
    }
 
    @Test
    void validatesEntireBatchBeforeAnyDatabaseWrite() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ProjectHubSyncController controller =
            new ProjectHubSyncController(jdbc, mapper, "a".repeat(40));

        var response = controller.sync("a".repeat(40), mapper.readTree("""
            {"projects":[
              {"id":"p1","name":"Valid first","status":"planning","progress":0},
              {"id":"p2","name":"Invalid second","status":"planning","progress":150}
            ]}
            """));

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        verifyNoInteractions(jdbc);
    }
 
    @Test
    void rejectsNonGithubRepositoryUrlWithoutWriting() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ProjectHubSyncController controller =
            new ProjectHubSyncController(jdbc, mapper, "a".repeat(40));

        var response = controller.sync("a".repeat(40), mapper.readTree("""
            {"projects":[{"id":"p1","name":"Project","status":"planning","progress":0,
              "github_url":"https://example.com/repo"}]}
            """));

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        verifyNoInteractions(jdbc);
    }

    @Test
    void rejectsNonObjectProjectWithoutWriting() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ProjectHubSyncController controller =
            new ProjectHubSyncController(jdbc, mapper, "a".repeat(40));

        var response = controller.sync("a".repeat(40), mapper.readTree("""
            {"projects":[null]}
            """));

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        verifyNoInteractions(jdbc);
    }
}
