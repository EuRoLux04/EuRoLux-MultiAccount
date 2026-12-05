package com.eurolux.desktop;

import com.eurolux.desktop.ipc.IpcService;
import com.eurolux.desktop.ui.AccountRow;
import javafx.application.Application;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.TilePane;
import javafx.scene.layout.VBox;
import javafx.scene.text.TextAlignment;
import javafx.stage.Stage;

/**
 * Root JavaFX window of the desktop application.
 *
 * <p>This is a UI skeleton: account launching, tiling and IPC are placeholders
 * wired to the status bar until the later stages are implemented.
 */
public final class EuRoLuxApp extends Application {
	private static final String APP_TITLE = "EuRoLux MultiAccount";
	private static final double MIN_WIDTH = 1100;
	private static final double MIN_HEIGHT = 700;

	private final IpcService ipcService = new IpcService();
	private final ObservableList<AccountRow> accounts = FXCollections.observableArrayList(
			new AccountRow("account-1", "Аккаунт 1", false),
			new AccountRow("account-2", "Аккаунт 2", false),
			new AccountRow("account-3", "Аккаунт 3", false),
			new AccountRow("account-4", "Аккаунт 4", false)
	);

	private final Label accountsHeader = new Label();
	private final Label statusLabel = new Label("Готово");
	private final Label ipcLabel = new Label("IPC: не подключено");
	private final Label fpsLabel = new Label("0 fps");

	private Stage stage;

	@Override
	public void start(Stage primaryStage) {
		this.stage = primaryStage;

		BorderPane root = new BorderPane();
		root.getStyleClass().add("root-pane");
		root.setTop(buildToolbar());
		root.setLeft(buildSidebar());
		root.setCenter(buildWorkspace());
		root.setBottom(buildStatusBar());

		Scene scene = new Scene(root, 1280, 800);
		var stylesheet = EuRoLuxApp.class.getResource("/com/eurolux/desktop/app.css");
		if (stylesheet != null) {
			scene.getStylesheets().add(stylesheet.toExternalForm());
		}

		primaryStage.setTitle(APP_TITLE);
		primaryStage.setMinWidth(MIN_WIDTH);
		primaryStage.setMinHeight(MIN_HEIGHT);
		primaryStage.setScene(scene);
		primaryStage.show();

		updateAccountsHeader();
	}

	@Override
	public void stop() {
		ipcService.stop();
	}

	private Node buildToolbar() {
		Button addAccount = new Button("Добавить аккаунт");
		Button startSelected = new Button("Запустить");
		Button startAll = new Button("Запустить все");
		ToggleButton broadcast = new ToggleButton("Broadcast");
		Button stopButton = new Button("СТОП");
		stopButton.getStyleClass().add("danger-button");

		addAccount.setTooltip(new Tooltip("Добавить новый аккаунт"));
		broadcast.setTooltip(new Tooltip("Отправлять команды всем аккаунтам"));
		stopButton.setTooltip(new Tooltip("Аварийная остановка всех аккаунтов"));

		addAccount.setOnAction(event -> showNotImplemented("Добавление аккаунта"));
		startSelected.setOnAction(event -> setStatus("Запуск выбранного аккаунта пока не реализован"));
		startAll.setOnAction(event -> setStatus("Массовый запуск пока не реализован"));
		broadcast.setOnAction(event -> setStatus(broadcast.isSelected()
				? "Broadcast включён — команды будут отправлены всем аккаунтам"
				: "Broadcast выключен"));
		stopButton.setOnAction(event -> triggerEmergencyStop());

		Region spacer = new Region();
		HBox.setHgrow(spacer, Priority.ALWAYS);

		HBox toolbar = new HBox(8, addAccount, startSelected, startAll, broadcast, spacer, stopButton);
		toolbar.getStyleClass().add("toolbar");
		toolbar.setAlignment(Pos.CENTER_LEFT);
		return toolbar;
	}

	private Node buildSidebar() {
		accountsHeader.getStyleClass().add("sidebar-header");

		ListView<AccountRow> accountList = new ListView<>(accounts);
		accountList.getStyleClass().add("account-list");
		accountList.setCellFactory(view -> new AccountCell());
		accountList.setPlaceholder(new Label("Нет аккаунтов"));
		VBox.setVgrow(accountList, Priority.ALWAYS);

		VBox sidebar = new VBox(accountsHeader, accountList);
		sidebar.getStyleClass().add("sidebar");
		sidebar.setPrefWidth(250);
		sidebar.setMinWidth(220);
		return sidebar;
	}

	private Node buildWorkspace() {
		TilePane tiles = new TilePane();
		tiles.getStyleClass().add("tile-pane");
		tiles.setPadding(new Insets(16));
		tiles.setHgap(16);
		tiles.setVgap(16);
		tiles.setPrefColumns(2);
		tiles.setTileAlignment(Pos.TOP_LEFT);
		for (AccountRow account : accounts) {
			tiles.getChildren().add(createAccountTile(account));
		}

		ScrollPane scroll = new ScrollPane(tiles);
		scroll.getStyleClass().add("workspace");
		scroll.setFitToWidth(true);
		scroll.setFitToHeight(true);
		scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
		return scroll;
	}

	private Node createAccountTile(AccountRow account) {
		Label title = new Label(account.displayName());
		title.getStyleClass().add("tile-title");
		Label state = new Label("не запущен");
		state.getStyleClass().add("tile-state");

		Region headerSpacer = new Region();
		HBox.setHgrow(headerSpacer, Priority.ALWAYS);
		HBox header = new HBox(8, title, headerSpacer, state);
		header.setAlignment(Pos.CENTER_LEFT);

		StackPane preview = new StackPane();
		preview.getStyleClass().add("mc-preview");
		preview.setPrefSize(300, 169);
		preview.setMinSize(300, 169);
		preview.setMaxSize(300, 169);
		Label previewText = new Label("Окно Minecraft\n(нативный тайлинг — этап 8)");
		previewText.getStyleClass().add("preview-text");
		previewText.setTextAlignment(TextAlignment.CENTER);
		preview.getChildren().add(previewText);

		VBox tile = new VBox(10, header, preview);
		tile.getStyleClass().add("tile");
		tile.setPrefWidth(324);
		tile.setMaxWidth(Region.USE_PREF_SIZE);
		return tile;
	}

	private Node buildStatusBar() {
		statusLabel.getStyleClass().add("status-text");
		ipcLabel.getStyleClass().add("status-meta");
		fpsLabel.getStyleClass().add("status-meta");

		Region spacer = new Region();
		HBox.setHgrow(spacer, Priority.ALWAYS);

		HBox statusBar = new HBox(16, statusLabel, spacer, ipcLabel, fpsLabel);
		statusBar.getStyleClass().add("status-bar");
		statusBar.setAlignment(Pos.CENTER_LEFT);
		return statusBar;
	}

	private void updateAccountsHeader() {
		long selected = accounts.stream().filter(AccountRow::selected).count();
		accountsHeader.setText("Аккаунты (" + selected + "/" + accounts.size() + ")");
	}

	private void setStatus(String message) {
		statusLabel.getStyleClass().remove("status-emergency");
		statusLabel.setText(message);
	}

	private void triggerEmergencyStop() {
		ipcService.stop();
		statusLabel.setText("EMERGENCY STOP");
		if (!statusLabel.getStyleClass().contains("status-emergency")) {
			statusLabel.getStyleClass().add("status-emergency");
		}
	}

	private void showNotImplemented(String action) {
		setStatus(action + ": не реализовано");

		Alert alert = new Alert(Alert.AlertType.INFORMATION);
		alert.setTitle(APP_TITLE);
		alert.setHeaderText(action + " пока не реализовано");
		alert.setContentText("Эта функция появится на следующем этапе разработки.");
		if (stage != null) {
			alert.initOwner(stage);
		}
		alert.showAndWait();
	}

	private final class AccountCell extends ListCell<AccountRow> {
		private final CheckBox checkBox = new CheckBox();
		private final Label name = new Label();
		private final HBox row = new HBox(10, checkBox, name);

		private AccountCell() {
			row.setAlignment(Pos.CENTER_LEFT);
			row.getStyleClass().add("account-row");
			getStyleClass().add("account-cell");
			checkBox.setOnAction(event -> {
				int index = getIndex();
				if (index < 0 || index >= accounts.size()) {
					return;
				}
				AccountRow current = accounts.get(index);
				accounts.set(index, current.withSelected(checkBox.isSelected()));
				updateAccountsHeader();
			});
		}

		@Override
		protected void updateItem(AccountRow item, boolean empty) {
			super.updateItem(item, empty);
			if (empty || item == null) {
				setGraphic(null);
				return;
			}
			checkBox.setSelected(item.selected());
			name.setText(item.displayName());
			setGraphic(row);
		}
	}
}
