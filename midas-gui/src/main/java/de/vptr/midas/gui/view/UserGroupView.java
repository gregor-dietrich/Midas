package de.vptr.midas.gui.view;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.annotation.Nullable;
import jakarta.inject.Inject;

import org.jboss.logging.Logger;

import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.Route;

import de.vptr.midas.gui.component.layout.AsyncSearchLayout;
import de.vptr.midas.gui.dto.UserGroupResponseDto;
import de.vptr.midas.gui.dto.UserResponseDto;
import de.vptr.midas.gui.service.UserGroupService;
import de.vptr.midas.gui.service.UserService;
import de.vptr.midas.gui.util.LoadOrder;
import de.vptr.midas.gui.util.LogSanitizer;
import de.vptr.midas.gui.util.UiConstants;

/** View for browsing and searching user groups. */
@Route(value = "groups", layout = MainLayout.class)
public class UserGroupView extends AbstractAsyncDataView implements BeforeEnterObserver {

    private static final Logger LOG = Logger.getLogger(UserGroupView.class);

    @Inject
    transient UserGroupService groupService;

    @Inject
    transient UserService userService;

    @Nullable
    private Grid<UserGroupResponseDto> myGroupsGrid;
    @Nullable
    private Grid<UserGroupResponseDto> otherGroupsGrid;
    @Nullable
    private AsyncSearchLayout searchLayout;

    private final LoadOrder groupLoads = new LoadOrder();

    /** Initializes UserGroupView. */
    public UserGroupView() {
        this.setSizeFull();
        this.setPadding(true);
        this.setSpacing(true);
    }

    @Override
    public void beforeEnter(final BeforeEnterEvent event) {
        this.buildUi();
        this.loadGroupsAsync();
    }

    private void buildUi() {
        this.removeAll();

        final var title = new H2("Groups");
        this.searchLayout =
                new AsyncSearchLayout(this::searchGroups, this::loadGroupsAsync, "Search by name...", "Search Groups");

        this.myGroupsGrid = this.createConfiguredGrid("400px");
        this.otherGroupsGrid = this.createConfiguredGrid(null);

        final var myGroupsHeader = new H3("My Groups");
        final var otherGroupsHeader = new H3("Other Groups");

        this.add(title, this.searchLayout, myGroupsHeader, Objects.requireNonNull(this.myGroupsGrid), otherGroupsHeader,
                Objects.requireNonNull(this.otherGroupsGrid));
    }

    private Grid<UserGroupResponseDto> createConfiguredGrid(@Nullable final String height) {
        final var grid = new Grid<>(UserGroupResponseDto.class, false);
        grid.addThemeVariants(GridVariant.LUMO_ROW_STRIPES);
        grid.setWidthFull();
        if (height != null) {
            grid.setHeight(height);
        } else {
            grid.setSizeFull();
        }

        grid.addComponentColumn(group -> {
            final var nameSpan = new Span(group.getName());
            nameSpan.getStyle().set("color", "var(--lumo-primary-text-color)");
            nameSpan.getStyle().set("cursor", "pointer");
            nameSpan.getStyle().set("width", "100%");
            nameSpan.getStyle().set("display", "block");
            nameSpan.addClickListener(ignore -> this.navigateToGroup(group));
            return nameSpan;
        }).setHeader("Name").setFlexGrow(2).setSortable(true);

        grid.addColumn(group -> group.getUserCount() != null ? group.getUserCount() : 0).setHeader("Members")
                .setWidth("120px").setFlexGrow(0).setSortable(true);

        grid.setPageSize(20);
        return grid;
    }

    private void navigateToGroup(final UserGroupResponseDto group) {
        this.getUI().ifPresent(ui -> ui.navigate("groups/" + group.getPublicId()));
    }

    private void loadGroupsAsync() {
        LOG.info("Starting async group loading");

        this.loadLatestAsync(this.groupLoads, () -> {
            LOG.info("Making REST calls to load groups and current user");
            return new GroupLoadResult(this.groupService.getAllGroups(0, UiConstants.DEFAULT_PAGE_SIZE),
                    this.loadMyGroups());
        }, result -> {
            LOG.infof("Successfully loaded %s total groups, %s user groups", result.allGroups().size(),
                    result.myGroups().size());

            this.updateGrids(result.allGroups(), result.myGroups());
        });
    }

    /** The user's own groups; none for a rank the API does not let read them, which may still search. */
    private List<UserGroupResponseDto> loadMyGroups() {
        return this.userService.getCurrentUser().filter(UserGroupView::mayReadGroups)
                .map(user -> this.groupService.getGroupsByUser(Objects.requireNonNull(user.getPublicId())))
                .orElseGet(List::of);
    }

    private static boolean mayReadGroups(final UserResponseDto user) {
        final var rank = user.getRank();
        return rank != null
                && (Boolean.TRUE.equals(rank.getUserGroupEdit()) || Boolean.TRUE.equals(rank.getUserGroupDelete()));
    }

    private void updateGrids(final List<UserGroupResponseDto> allGroups, final List<UserGroupResponseDto> myGroups) {
        final Set<String> myGroupIds =
                myGroups.stream().map(UserGroupResponseDto::getPublicId).collect(Collectors.toSet());

        final var otherGroups = allGroups.stream().filter(group -> !myGroupIds.contains(group.getPublicId())).toList();

        Objects.requireNonNull(this.myGroupsGrid).setItems(myGroups);
        Objects.requireNonNull(this.otherGroupsGrid).setItems(otherGroups);
    }

    private void searchGroups(final String query) {
        final var sl = Objects.requireNonNull(this.searchLayout);
        sl.setSearching(true);
        LOG.infof("Starting async group search with query: %s", LogSanitizer.sanitize(query));

        this.searchLatestAsync(this.groupLoads, () -> {
            LOG.info("Making REST call to search groups");
            return new GroupLoadResult(this.groupService.searchGroups(query), this.loadMyGroups());
        }, result -> {
            LOG.infof("Successfully found %s groups matching query", result.allGroups().size());

            final Set<String> myGroupIds =
                    result.myGroups().stream().map(UserGroupResponseDto::getPublicId).collect(Collectors.toSet());

            final var myResults =
                    result.allGroups().stream().filter(group -> myGroupIds.contains(group.getPublicId())).toList();

            this.updateGrids(result.allGroups(), myResults);
        }, () -> sl.setSearching(false));
    }

    private record GroupLoadResult(List<UserGroupResponseDto> allGroups, List<UserGroupResponseDto> myGroups) {
    }
}
