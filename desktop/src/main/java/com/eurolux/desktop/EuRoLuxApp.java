package com.eurolux.desktop;

import com.eurolux.core.protocol.StateMessage;
import com.eurolux.desktop.account.AccountProfile;
import com.eurolux.desktop.account.AccountStore;
import com.eurolux.desktop.ipc.IpcService;
import com.eurolux.desktop.launch.ClientLauncher;
import com.eurolux.desktop.launch.LauncherConfig;
import com.eurolux.desktop.ui.AccountRow;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.TilePane;
import javafx.scene.layout.VBox;
import javafx.scene.text.TextAlignment;
import javafx.stage.Stage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Root JavaFX window of the desktop application.
 *
 * <p>Owns the account list, the launcher and the IPC service. Heavy work
 * (starting Java, pipe I/O, stopping processes) runs off the JavaFX thread;
 * listeners marshal UI updates with {@link Platform#runLater(Runnable)}.
 */
public final class EuRoLuxApp extends Application {
	private static final String APP_TITLE = "EuRoLux MultiAccount";
	private static final double MIN_WIDTH = 1100;
	private static final double MIN_HEIGHT = 700;

	private final AccountStore accountStore = AccountStore.defaultStore();
	private final IpcService ipcService = new IpcService();
	private final ClientLauncher clientLauncher = new ClientLauncher();
	private final ObservableList<AccountRow> accounts = FXCollections.observableArrayList();
	private final Map<String, AccountProfile> profiles = new LinkedHashMap<>();

	private final Label accountsHeader = new Label();
	private final Label statusLabel = new Label("Готово");
	private final Label ipcLabel = new Label("IPC: 0 сессий");
	private final Label fpsLabel = new Label("0 fps");
	private final Map<String, Label> tileStateLabels = new HashMap<>();
	private final Map<String, Label> tileDetailLabels = new HashMap<>();

	private final ToggleButton broadcast = new ToggleButton("Broadcast");
	private final TilePane tiles = new TilePane();

	private LauncherConfig config = LauncherConfig.load();
	private Stage stage;
	private ListView<AccountRow> accountList;

	@Override
	public void start(Stage primaryStage) {
		this.stage = primaryStage;
		loadAccounts();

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

		ipcService.addStatusListener(this::onIpcStatus);
		ipcService.addStateListener(this::onIpcState);
		clientLauncher.addListener(new ClientLauncher.Listener() {
			@Override
			public void onStarted(String accountId, long pid) {
				onProcessStarted(accountId, pid);
			}

			@Override
			public void onExited(String accountId, int exitCode) {
				onProcessExited(accountId, exitCode);
			}

			@Override
			public void onFailed(String accountId, String message) {
				onProcessFailed(accountId, message);
			}
		});

		rebuildTiles();
		updateAccountsHeader();
		setStatus("Настройки: " + config.versionId() + " · " + config.gameRootPath());
	}

	@Override
	public void stop() {
		ipcService.stop();
		clientLauncher.stopAll(true);
	}

	// ------------------------------------------------------------------
	// Accounts
	// ------------------------------------------------------------------

	private void loadAccounts() {
		List<AccountProfile> loaded;
		try {
			loaded = accountStore.load();
		} catch (IOException e) {
			loaded = List.of();
			setStatus("Не удалось прочитать accounts.json: " + e.getMessage());
		}

		if (loaded.isEmpty() && !Files.exists(accountStore.file())) {
			List<AccountProfile> imported = AccountStore.importTLauncher(AccountStore.tlauncherProfilesPath());
			if (!imported.isEmpty()) {
				loaded = imported;
				try {
					accountStore.save(loaded);
				} catch (IOException e) {
					setStatus("Не удалось сохранить импорт аккаунтов: " + e.getMessage());
				}
			}
		}

		for (AccountProfile profile : loaded) {
			if (profiles.putIfAbsent(profile.id(), profile) == null) {
				accounts.add(new AccountRow(profile.id(), profile.displayName(), false));
			}
		}
	}

	private void persistAccounts() {
		try {
			accountStore.save(List.copyOf(profiles.values()));
		} catch (IOException e) {
			showAlert(Alert.AlertType.ERROR, "Аккаунты",
					"Не удалось сохранить аккаунты: " + e.getMessage());
		}
	}

	private void showAddAccountDialog() {
		TextInputDialog dialog = new TextInputDialog();
		dialog.setTitle(APP_TITLE);
		dialog.setHeaderText("Новый offline-аккаунт");
		dialog.setContentText("Имя игрока:");
		if (stage != null) {
			dialog.initOwner(stage);
		}
		Optional<String> result = dialog.showAndWait();
		if (result.isEmpty()) {
			return;
		}

		String username = result.get().trim();
		if (!username.matches("[A-Za-z0-9_]{1,32}")) {
			showAlert(Alert.AlertType.WARNING, "Аккаунт",
					"Имя может содержать только латиницу, цифры и подчёркивание (до 32 символов).");
			return;
		}
		boolean duplicate = profiles.values().stream()
				.anyMatch(profile -> profile.username().equalsIgnoreCase(username));
		if (duplicate) {
			showAlert(Alert.AlertType.WARNING, "Аккаунт", "Аккаунт с таким именем уже добавлен.");
			return;
		}

		AccountProfile profile = AccountProfile.offline(username);
		profiles.put(profile.id(), profile);
		accounts.add(new AccountRow(profile.id(), profile.displayName(), false));
		persistAccounts();
		rebuildTiles();
		updateAccountsHeader();
		setStatus("Добавлен аккаунт " + profile.displayName() + " (offline)");
	}

	private void importTLauncherAccounts() {
		List<AccountProfile> imported = AccountStore.importTLauncher(AccountStore.tlauncherProfilesPath());
		int added = 0;
		for (AccountProfile profile : imported) {
			if (profiles.containsKey(profile.id())) {
				continue;
			}
			boolean duplicateName = profiles.values().stream()
					.anyMatch(existing -> existing.username().equalsIgnoreCase(profile.username()));
			if (duplicateName) {
				continue;
			}
			profiles.put(profile.id(), profile);
			accounts.add(new AccountRow(profile.id(), profile.displayName(), false));
			added++;
		}
		if (added > 0) {
			persistAccounts();
			rebuildTiles();
			updateAccountsHeader();
			setStatus("Импортировано аккаунтов: " + added);
		} else {
			setStatus("Новых аккаунтов в TLauncher не найдено");
		}
	}

	// ------------------------------------------------------------------
	// UI construction
	// ------------------------------------------------------------------

	private Node buildToolbar() {
		Button addAccount = new Button("Добавить аккаунт");
		Button importAccounts = new Button("Импорт");
		Button startSelected = new Button("Запустить");
		Button startAll = new Button("Запустить все");
		Button stopSelected = new Button("Остановить");
		Button settings = new Button("Настройки");
		Button stopButton = new Button("СТОП ВСЕ");
		stopButton.getStyleClass().add("danger-button");

		addAccount.setTooltip(new Tooltip("Добавить offline-аккаунт"));
		importAccounts.setTooltip(new Tooltip("Импортировать plain-аккаунты из TLauncher"));
		broadcast.setTooltip(new Tooltip("Режим команд для всех аккаунтов (следующий этап)"));
		stopSelected.setTooltip(new Tooltip("Остановить выбранные клиенты"));
		settings.setTooltip(new Tooltip("Каталог игры, версия, Java, память"));
		stopButton.setTooltip(new Tooltip("Аварийная остановка всех аккаунтов"));

		addAccount.setOnAction(event -> showAddAccountDialog());
		importAccounts.setOnAction(event -> importTLauncherAccounts());
		startSelected.setOnAction(event -> startAccounts(
				accounts.stream().filter(AccountRow::selected).toList()));
		startAll.setOnAction(event -> startAccounts(List.copyOf(accounts)));
		stopSelected.setOnAction(event -> stopAccounts(
				accounts.stream().filter(AccountRow::selected).toList(), false));
		settings.setOnAction(event -> showSettingsDialog());
		broadcast.setOnAction(event -> setStatus(broadcast.isSelected()
				? "Broadcast включён — команды будут отправлены всем аккаунтам"
				: "Broadcast выключен"));
		stopButton.setOnAction(event -> triggerEmergencyStop());

		Region spacer = new Region();
		HBox.setHgrow(spacer, Priority.ALWAYS);

		HBox toolbar = new HBox(8, addAccount, importAccounts, startSelected, startAll,
				stopSelected, broadcast, spacer, settings, stopButton);
		toolbar.getStyleClass().add("toolbar");
		toolbar.setAlignment(Pos.CENTER_LEFT);
		return toolbar;
	}

	private Node buildSidebar() {
		accountsHeader.getStyleClass().add("sidebar-header");

		accountList = new ListView<>(accounts);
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
		tiles.getStyleClass().add("tile-pane");
		tiles.setPadding(new Insets(16));
		tiles.setHgap(16);
		tiles.setVgap(16);
		tiles.setPrefColumns(2);
		tiles.setTileAlignment(Pos.TOP_LEFT);

		ScrollPane scroll = new ScrollPane(tiles);
		scroll.getStyleClass().add("workspace");
		scroll.setFitToWidth(true);
		scroll.setFitToHeight(true);
		scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
		return scroll;
	}

	private void rebuildTiles() {
		tiles.getChildren().clear();
		tileStateLabels.clear();
		tileDetailLabels.clear();
		for (AccountRow account : accounts) {
			tiles.getChildren().add(createAccountTile(account));
		}
	}

	private Node createAccountTile(AccountRow account) {
		Label title = new Label(account.displayName());
		title.getStyleClass().add("tile-title");
		Label state = new Label(ipcService.statusOf(account.id()));
		state.getStyleClass().add("tile-state");
		Label detail = new Label(detailFor(account.id()));
		detail.getStyleClass().add("preview-text");
		detail.setTextAlignment(TextAlignment.CENTER);

		Button stop = new Button("Стоп");
		stop.setOnAction(event -> stopAccounts(List.of(account), false));

		Region headerSpacer = new Region();
		HBox.setHgrow(headerSpacer, Priority.ALWAYS);
		HBox header = new HBox(8, title, headerSpacer, stop, state);
		header.setAlignment(Pos.CENTER_LEFT);

		StackPane preview = new StackPane();
		preview.getStyleClass().add("mc-preview");
		preview.setPrefSize(300, 169);
		preview.setMinSize(300, 169);
		preview.setMaxSize(300, 169);
		preview.getChildren().add(detail);

		VBox tile = new VBox(10, header, preview);
		tile.getStyleClass().add("tile");
		tile.setPrefWidth(324);
		tile.setMaxWidth(Region.USE_PREF_SIZE);

		tileStateLabels.put(account.id(), state);
		tileDetailLabels.put(account.id(), detail);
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

	// ------------------------------------------------------------------
	// Settings
	// ------------------------------------------------------------------

	private void showSettingsDialog() {
		Dialog<ButtonType> dialog = new Dialog<>();
		dialog.setTitle("Настройки запуска");
		dialog.setHeaderText("Параметры Minecraft и лаунчера");
		if (stage != null) {
			dialog.initOwner(stage);
		}
		ButtonType save = new ButtonType("Сохранить", ButtonBar.ButtonData.OK_DONE);
		dialog.getDialogPane().getButtonTypes().addAll(save, ButtonType.CANCEL);

		TextField gameRoot = new TextField(config.gameRoot());
		TextField version = new TextField(config.versionId());
		TextField javaPath = new TextField(config.javaPath());
		TextField memory = new TextField(Integer.toString(config.memoryMb()));
		TextField width = new TextField(Integer.toString(config.windowWidth()));
		TextField height = new TextField(Integer.toString(config.windowHeight()));
		TextField modJar = new TextField(config.modJar());

		GridPane grid = new GridPane();
		grid.setHgap(10);
		grid.setVgap(8);
		grid.setPadding(new Insets(10));
		int row = 0;
		grid.addRow(row++, new Label("Каталог игры:"), gameRoot);
		grid.addRow(row++, new Label("Версия (JSON):"), version);
		grid.addRow(row++, new Label("Java:"), javaPath);
		grid.addRow(row++, new Label("Память, МБ:"), memory);
		grid.addRow(row++, new Label("Ширина окна:"), width);
		grid.addRow(row++, new Label("Высота окна:"), height);
		grid.addRow(row, new Label("Jar мода:"), modJar);
		dialog.getDialogPane().setContent(grid);
		dialog.getDialogPane().setPrefWidth(760);

		Optional<ButtonType> result = dialog.showAndWait();
		if (result.isEmpty() || result.get() != save) {
			return;
		}

		LauncherConfig updated = new LauncherConfig(
				gameRoot.getText(),
				version.getText(),
				javaPath.getText(),
				parseInt(memory.getText(), LauncherConfig.DEFAULT_MEMORY_MB),
				parseInt(width.getText(), LauncherConfig.DEFAULT_WIDTH),
				parseInt(height.getText(), LauncherConfig.DEFAULT_HEIGHT),
				modJar.getText(),
				config.instanceRoot()
		).normalized();

		try {
			updated.save(LauncherConfig.configFile());
			config = updated;
			setStatus("Настройки сохранены: " + config.versionId() + " · " + config.gameRootPath());
			if (config.modJarPath().isEmpty()) {
				showAlert(Alert.AlertType.WARNING, "Мод не найден",
						"Jar мода не найден. Соберите :fabric-mod:build или укажите путь в настройках.");
			}
		} catch (IOException e) {
			showAlert(Alert.AlertType.ERROR, "Настройки",
					"Не удалось сохранить config.json: " + e.getMessage());
		}
	}

	// ------------------------------------------------------------------
	// Launch / stop
	// ------------------------------------------------------------------

	private void startAccounts(List<AccountRow> rows) {
		if (rows.isEmpty()) {
			setStatus("Нет выбранных аккаунтов");
			return;
		}
		config = LauncherConfig.load();
		if (config.modJarPath().isEmpty()) {
			showAlert(Alert.AlertType.WARNING, "Мод не найден",
					"Jar мода не найден. Соберите :fabric-mod:build или укажите путь в настройках.");
		}

		int started = 0;
		List<String> failures = new ArrayList<>();
		for (AccountRow row : rows) {
			AccountProfile profile = profiles.get(row.id());
			if (profile == null) {
				continue;
			}
			if (clientLauncher.isRunning(profile.id())) {
				started++;
				continue;
			}
			try {
				Path instance = config.instanceDir(profile.id());
				ipcService.startAccount(profile.id(), instance);
				clientLauncher.start(profile, config);
				started++;
			} catch (Exception e) {
				ipcService.stopAccount(profile.id());
				failures.add(profile.displayName() + ": " + safeMessage(e));
			}
		}

		if (failures.isEmpty()) {
			setStatus("Запущено клиентов: " + started);
		} else {
			setStatus("Запущено " + started + ", ошибок " + failures.size()
					+ " — " + failures.get(0));
		}
	}

	private void stopAccounts(List<AccountRow> rows, boolean force) {
		if (rows.isEmpty()) {
			setStatus("Нет выбранных аккаунтов");
			return;
		}
		Thread worker = new Thread(() -> {
			for (AccountRow row : rows) {
				clientLauncher.stop(row.id(), force);
				ipcService.stopAccount(row.id());
			}
			Platform.runLater(() -> setStatus("Остановлено аккаунтов: " + rows.size()));
		}, "eurolux-stop-selected");
		worker.setDaemon(true);
		worker.start();
	}

	private void triggerEmergencyStop() {
		statusLabel.setText("EMERGENCY STOP...");
		if (!statusLabel.getStyleClass().contains("status-emergency")) {
			statusLabel.getStyleClass().add("status-emergency");
		}

		Thread worker = new Thread(() -> {
			int sent = ipcService.sendStopToAll(true, "desktop emergency stop");
			clientLauncher.stopAll(true);
			ipcService.stopAll();
			Platform.runLater(() -> {
				statusLabel.setText("EMERGENCY STOP (stop отправлен: " + sent + ")");
				ipcLabel.setText("IPC: 0 сессий");
				if (!statusLabel.getStyleClass().contains("status-emergency")) {
					statusLabel.getStyleClass().add("status-emergency");
				}
			});
		}, "eurolux-emergency-stop");
		worker.setDaemon(true);
		worker.start();
	}

	// ------------------------------------------------------------------
	// IPC / process events
	// ------------------------------------------------------------------

	private void onIpcStatus(String accountId, String status) {
		Platform.runLater(() -> {
			Label state = tileStateLabels.get(accountId);
			if (state != null) {
				state.setText(status);
			}
			long active = accounts.stream()
					.filter(account -> ipcService.isAccountStarted(account.id()))
					.count();
			ipcLabel.setText("IPC: " + active + " сессий");
		});
	}

	private void onIpcState(String accountId, StateMessage state) {
		String server = state.player().server().isBlank() ? "singleplayer" : state.player().server();
		String text = server + "\n" + state.fps() + " fps · HP "
				+ String.format(Locale.ROOT, "%.1f", state.player().health());
		Platform.runLater(() -> {
			Label detail = tileDetailLabels.get(accountId);
			if (detail != null) {
				detail.setText(text);
			}
			fpsLabel.setText(state.fps() + " fps");
		});
	}

	private void onProcessStarted(String accountId, long pid) {
		Platform.runLater(() -> {
			Label detail = tileDetailLabels.get(accountId);
			if (detail != null) {
				detail.setText("Процесс запущен\nPID " + pid + "\nожидание мода...");
			}
			setStatus("Клиент запущен (PID " + pid + "), ожидание подключения мода...");
		});
	}

	private void onProcessExited(String accountId, int exitCode) {
		ipcService.stopAccount(accountId);
		Platform.runLater(() -> {
			Label state = tileStateLabels.get(accountId);
			if (state != null) {
				state.setText("процесс завершён");
			}
			Label detail = tileDetailLabels.get(accountId);
			if (detail != null) {
				detail.setText("Процесс завершён\nкод " + exitCode);
			}
			setStatus("Клиент завершился (код " + exitCode + ")");
		});
	}

	private void onProcessFailed(String accountId, String message) {
		Platform.runLater(() -> {
			Label state = tileStateLabels.get(accountId);
			if (state != null) {
				state.setText("ошибка запуска");
			}
			Label detail = tileDetailLabels.get(accountId);
			if (detail != null) {
				detail.setText(message);
			}
			setStatus("Ошибка запуска: " + message);
		});
	}

	// ------------------------------------------------------------------
	// Helpers
	// ------------------------------------------------------------------

	private String detailFor(String accountId) {
		StateMessage state = ipcService.lastState(accountId);
		if (state != null) {
			String server = state.player().server().isBlank() ? "singleplayer" : state.player().server();
			return server + "\n" + state.fps() + " fps · HP "
					+ String.format(Locale.ROOT, "%.1f", state.player().health());
		}
		long pid = clientLauncher.pid(accountId);
		if (pid > 0) {
			return "Процесс запущен\nPID " + pid + "\nожидание мода...";
		}
		return "Окно Minecraft\nне запущено";
	}

	private void setStatus(String message) {
		statusLabel.getStyleClass().remove("status-emergency");
		statusLabel.setText(message);
	}

	private void showAlert(Alert.AlertType type, String header, String content) {
		Alert alert = new Alert(type);
		alert.setTitle(APP_TITLE);
		alert.setHeaderText(header);
		alert.setContentText(content);
		if (stage != null) {
			alert.initOwner(stage);
		}
		alert.showAndWait();
	}

	private static int parseInt(String value, int fallback) {
		if (value == null || value.isBlank()) {
			return fallback;
		}
		try {
			return Integer.parseInt(value.trim());
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	private static String safeMessage(Throwable error) {
		String message = error.getMessage();
		if (message == null || message.isBlank()) {
			return error.getClass().getSimpleName();
		}
		return message;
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
			AccountProfile profile = profiles.get(item.id());
			checkBox.setSelected(item.selected());
			name.setText(profile == null
					? item.displayName()
					: profile.displayName() + " (" + profile.username() + ")");
			setGraphic(row);
		}
	}
}
