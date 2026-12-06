package com.example.tasks.controller;

import com.example.tasks.entity.ProjectBoard;
import com.example.tasks.repository.ProjectBoardRepository;
import com.example.tasks.repository.TaskCommentRepository;
import com.example.tasks.repository.TaskItemRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class TaskTrackerControllerIntegrationTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private ProjectBoardRepository boardRepository;
    @Autowired private TaskItemRepository taskRepository;
    @Autowired private TaskCommentRepository commentRepository;

    @BeforeEach
    void clean() {
        commentRepository.deleteAll();
        taskRepository.deleteAll();
        boardRepository.deleteAll();
    }

    @Test void createAndListBoard_succeeds() throws Exception {
        mockMvc.perform(post("/api/boards").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"CORE\",\"name\":\"Core Platform\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.code").value("CORE"));
        mockMvc.perform(get("/api/boards")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
    }

    @Test void createBoard_duplicateCode_returns409() throws Exception {
        String json = "{\"code\":\"DUP\",\"name\":\"Dup\"}";
        mockMvc.perform(post("/api/boards").contentType(MediaType.APPLICATION_JSON).content(json)).andExpect(status().isCreated());
        mockMvc.perform(post("/api/boards").contentType(MediaType.APPLICATION_JSON).content(json)).andExpect(status().isConflict());
    }

    @Test void getBoard_notFound_returns404() throws Exception {
        mockMvc.perform(get("/api/boards/999")).andExpect(status().isNotFound());
    }

    @Test void createTask_valid_returns201() throws Exception {
        ProjectBoard b = boardRepository.save(new ProjectBoard("API", "API Board"));
        mockMvc.perform(post("/api/tasks").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardId\":" + b.getId() + ",\"title\":\"Add pagination\",\"storyPoints\":3}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("TODO"));
    }

    @Test void createTask_missingBoard_returns404() throws Exception {
        mockMvc.perform(post("/api/tasks").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardId\":9999,\"title\":\"Bad\",\"storyPoints\":1}"))
                .andExpect(status().isNotFound());
    }

    @Test void createTask_invalidPoints_returns400() throws Exception {
        ProjectBoard b = boardRepository.save(new ProjectBoard("VAL", "Val"));
        mockMvc.perform(post("/api/tasks").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardId\":" + b.getId() + ",\"title\":\"Bad\",\"storyPoints\":0}"))
                .andExpect(status().isBadRequest());
    }

    @Test void listTasksByBoardAndStatus_filtersCorrectly() throws Exception {
        ProjectBoard b = boardRepository.save(new ProjectBoard("FLT", "Filter"));
        String t1 = mockMvc.perform(post("/api/tasks").contentType(MediaType.APPLICATION_JSON)
                .content("{\"boardId\":" + b.getId() + ",\"title\":\"T1\",\"storyPoints\":2}"))
                .andReturn().getResponse().getContentAsString();
        String t1Id = t1.replaceAll(".*\"id\":(\\d+).*", "$1");

        mockMvc.perform(post("/api/tasks").contentType(MediaType.APPLICATION_JSON)
                .content("{\"boardId\":" + b.getId() + ",\"title\":\"T2\",\"storyPoints\":2}")).andExpect(status().isCreated());

        mockMvc.perform(patch("/api/tasks/" + t1Id + "/status").contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"IN_PROGRESS\"}")).andExpect(status().isOk());

        mockMvc.perform(get("/api/tasks?boardId=" + b.getId() + "&status=IN_PROGRESS"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
    }

    @Test void transition_doneToTodo_returns409() throws Exception {
        ProjectBoard b = boardRepository.save(new ProjectBoard("TRN", "Transition"));
        String t = mockMvc.perform(post("/api/tasks").contentType(MediaType.APPLICATION_JSON)
                .content("{\"boardId\":" + b.getId() + ",\"title\":\"Done task\",\"storyPoints\":1}"))
                .andReturn().getResponse().getContentAsString();
        String id = t.replaceAll(".*\"id\":(\\d+).*", "$1");

        mockMvc.perform(patch("/api/tasks/" + id + "/status").contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"DONE\"}")).andExpect(status().isOk());
        mockMvc.perform(patch("/api/tasks/" + id + "/status").contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"TODO\"}")).andExpect(status().isConflict());
    }

    @Test void transition_missingStatus_returns400() throws Exception {
        ProjectBoard b = boardRepository.save(new ProjectBoard("MS", "MS"));
        String t = mockMvc.perform(post("/api/tasks").contentType(MediaType.APPLICATION_JSON)
                .content("{\"boardId\":" + b.getId() + ",\"title\":\"Task\",\"storyPoints\":1}"))
                .andReturn().getResponse().getContentAsString();
        String id = t.replaceAll(".*\"id\":(\\d+).*", "$1");

        mockMvc.perform(patch("/api/tasks/" + id + "/status").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test void addAndListComments_succeeds() throws Exception {
        ProjectBoard b = boardRepository.save(new ProjectBoard("CMT", "Comments"));
        String t = mockMvc.perform(post("/api/tasks").contentType(MediaType.APPLICATION_JSON)
                .content("{\"boardId\":" + b.getId() + ",\"title\":\"Review\",\"storyPoints\":2}"))
                .andReturn().getResponse().getContentAsString();
        String id = t.replaceAll(".*\"id\":(\\d+).*", "$1");

        mockMvc.perform(post("/api/tasks/" + id + "/comments").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"author\":\"dev\",\"body\":\"Started work\"}"))
                .andExpect(status().isCreated());
        mockMvc.perform(get("/api/tasks/" + id + "/comments"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
    }

    @Test void addComment_blankBody_returns400() throws Exception {
        ProjectBoard b = boardRepository.save(new ProjectBoard("CMT2", "Comments2"));
        String t = mockMvc.perform(post("/api/tasks").contentType(MediaType.APPLICATION_JSON)
                .content("{\"boardId\":" + b.getId() + ",\"title\":\"Review\",\"storyPoints\":2}"))
                .andReturn().getResponse().getContentAsString();
        String id = t.replaceAll(".*\"id\":(\\d+).*", "$1");

        mockMvc.perform(post("/api/tasks/" + id + "/comments").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"author\":\"dev\",\"body\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test void getTask_missing_returns404() throws Exception {
        mockMvc.perform(get("/api/tasks/9999")).andExpect(status().isNotFound());
    }
}
