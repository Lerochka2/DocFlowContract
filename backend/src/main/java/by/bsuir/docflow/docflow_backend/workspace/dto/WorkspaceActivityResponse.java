package by.bsuir.docflow.docflow_backend.workspace.dto;

import java.util.List;

/** передаёт данные активности для графиков рабочего пространства. */
public record WorkspaceActivityResponse(

        int days,

        long today,

        long last7Days,

        long last30Days,

        double averagePerDay30,

        long maxDailyDocuments,

        List<WorkspaceActivityDayResponse> activity,

        List<WorkspaceActivityTimeSlotResponse> timeActivity

) {
}