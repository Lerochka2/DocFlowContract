package by.bsuir.docflow.docflow_backend.workspace.web;

import by.bsuir.docflow.docflow_backend.workspace.dto.WorkspaceActivityResponse;
import by.bsuir.docflow.docflow_backend.workspace.service.WorkspaceActivityService;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** отдаёт данные активности по документам для графиков. */
@RestController
@RequestMapping("/api/workspace")
public class WorkspaceActivityController {

    private final WorkspaceActivityService
            workspaceActivityService;


    public WorkspaceActivityController(
            WorkspaceActivityService workspaceActivityService
    ) {

        this.workspaceActivityService =
                workspaceActivityService;
    }


    @GetMapping("/activity")
    public WorkspaceActivityResponse getActivity(
            @RequestParam(
                    defaultValue = "90"
            )
            int days
    ) {

        return workspaceActivityService
                .getActivity(
                        days
                );
    }
}