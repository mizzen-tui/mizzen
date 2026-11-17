package mizzen.examples;

import java.awt.BasicStroke;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import javax.imageio.ImageIO;

import mizzen.app.TUIApp;
import mizzen.components.ButtonBar;
import mizzen.components.Component;
import mizzen.components.TextComponent;
import mizzen.components.composite.HorizontalPanel;
import mizzen.components.input.Button;
import mizzen.components.input.DropdownListBox;
import mizzen.components.input.Slider;
import mizzen.components.input.TextInput;
import mizzen.components.modal.Dialog;
import mizzen.components.plot.image.ImageViewerFactory;
import mizzen.components.plot.RenderType;
import mizzen.components.plot.image.ImageViewerFactory.RGBPlotPredicate;
import mizzen.components.plot.image.ImageViewerFactory.RGBToAnsiColorControlCode;
import mizzen.components.scroll.ScrollableComponent;
import mizzen.controlcodes.color.Color;
import mizzen.controlcodes.color.Colors;
import mizzen.controlcodes.color.Colors.FGBGColors;
import mizzen.core.Canvas;
import mizzen.core.ScreenCanvasBackend;
import mizzen.core.StringCanvasBackEnd;
import mizzen.events.EventHandler;
import mizzen.events.OnIdleEventEventHandler;
import mizzen.events.TerminalEvent;
import mizzen.events.TimedRequestedController;
import mizzen.events.keyboard.KeyInputEventHandler;
import mizzen.events.keyboard.Keys;
import mizzen.geom.Dimension;
import mizzen.util.ElapsedTime;
import mizzen.util.Logging;

public class ReadImageFileToScreenTest {

    public static void main(String[] args) throws Exception {
        
        Logging.setEnabled(true);

        Image imageToView = getFileData(args);

        new TUIApp(args)
                .setEmptyChar(' ')
                .setDefaultMainApplicationPanel()
                .confirmOnExit()
                .setOnReadyStart((tApp)-> {

            Color viewerTextColor = Colors.DEFAULT_COLOR;

            Dimension desiredImgSize = new Dimension.Simple(tApp.getMainApplicationPanel().getHeight()-8,tApp.getMainApplicationPanel().getWidth()-4);
            
            ButtonBar bannerPanel = new ButtonBar().setHorizontalSpacer(1);
            bannerPanel.setBorder(false);
            bannerPanel.setNoBorderChars();

            bannerPanel.addComponent(new TextComponent(new FGBGColors(Colors.BCya,Colors.On_Whi),"Image to ASCII"));

            Button saveButton = new Button("Save");
            bannerPanel.addComponent(saveButton);

            Button updateToggler = new Button(Colors.IYel,"             ");
            updateToggler.setHotKey(Keys.CTRL_U_KEYSTROKE);
            updateToggler.setDisplayHotKey(true);
            KeyInputEventHandler toggleUpdateHandler = TestsCommon.toggleScreenupStrategyKeyboardHandling(Keys.CTRL_U_KEYSTROKE, 
                                                                                                          tApp.getCanvas(), 
                                                                                                          tApp.getEventBus(), 
                                                                                                          (u)->{
                                                                                                              updateToggler.setButtonText(String.format("Update: %-20s",String.valueOf(u)));
                                                                                                          });
            updateToggler.onChange(toggleUpdateHandler);
            bannerPanel.addComponent(updateToggler);

            DropdownListBox<ImageViewerFactory.RGBToAnsiColorControlCode> colorMapDDLB = new DropdownListBox<ImageViewerFactory.RGBToAnsiColorControlCode>(ImageViewerFactory.colorMap());
            colorMapDDLB.setSelected(0);
            bannerPanel.addComponent(colorMapDDLB);

            DropdownListBox<ImageViewerFactory.RGBPlotPredicate> plotPredicatesDDLB = new DropdownListBox<ImageViewerFactory.RGBPlotPredicate>(ImageViewerFactory.plotPointPredicateOptions());
            plotPredicatesDDLB.setSelected(0);
            bannerPanel.addComponent(plotPredicatesDDLB);

            DropdownListBox<String> gradientsDDLB = new DropdownListBox<String>(ImageViewerFactory.standardAsciiGradients());
            gradientsDDLB.setMaxItemWidth(15);
            gradientsDDLB.setSelected(0);
            bannerPanel.addComponent(gradientsDDLB);

            bannerPanel.addButton(Colors.IGre,"CTRL-C",Keys.CTRL_C_KEYSTROKE, (te) -> tApp.getTerminateAppHotKeyEventHandler().handle(te)  );

            bannerPanel.addComponent(new TextComponent(" to quit "));

            HorizontalPanel hp2ndRow = new HorizontalPanel();
            hp2ndRow.setEmptyChar('X');
//            Button useBrailleToggleButton = new Button(Colors.Whi, "Braille Renderer", true);
            DropdownListBox<RenderType> imageRendererTypeDDLB = new DropdownListBox<RenderType>(ImageViewerFactory.imageRenderTypeOptions());
            imageRendererTypeDDLB.setSelected(0);

            hp2ndRow.add(imageRendererTypeDDLB);

            // the colours more saturated and brighter (0 - 100): thin Braille dots and Ascii strokes stand out
            Slider enhance = new Slider(0, 100).value(0);
            hp2ndRow.add(new TextComponent(" Enhance "));
            hp2ndRow.add(enhance);
            hp2ndRow.add(new TextComponent(" "));

            TextComponent gradientLabel = new TextComponent("Current gradient:");
            hp2ndRow.add(gradientLabel);
            TextInput currentGradientTextBox = new TextInput(10).setColor(Colors.IYel);
            currentGradientTextBox.setText("");

            Button reverseGradientText = new Button(Colors.IRed,"Reverse");
            reverseGradientText.setHotKey(Keys.CTRL_R_KEYSTROKE);
            reverseGradientText.setDisplayHotKey(true);

            hp2ndRow.add(reverseGradientText);
            hp2ndRow.add(currentGradientTextBox);

            TextComponent loadingImage = new TextComponent(Colors.BGre, "  ..   ");

            ScrollableComponent sc = new ScrollableComponent(viewerTextColor, 
                                                             (Dimension)tApp.getMainApplicationPanel(), 
                                                             loadingImage);
            sc.setFillOnClear(false);
            //sc.setEmptyChar('░');

            sc.resize(  new Dimension.Simple(sc.getHeight()-4, sc.getWidth()));

            tApp.getMainApplicationPanel().add(1,1, bannerPanel);
            tApp.getMainApplicationPanel().add(2,1, hp2ndRow);

            tApp.getMainApplicationPanel().add(4,0, sc);

            Consumer<Dimension>  buildImageViewer = (size) -> {

                Dimension newImageSize = new Dimension.Simple(sc.getHeight()-2, sc.getWidth()-2);

                String loadingText = Colors.coloredText(Colors.BGre,"Loading image ..  Size: ") + 
                                     Colors.coloredText(Colors.Yel, String.valueOf(newImageSize));

                sc.setTitle(loadingText);
                tApp.doRefreshCanvasIfModified();

                new Thread(()->{
                    try {
                        RGBPlotPredicate toPlotOrNot        =  plotPredicatesDDLB.getValue();
                        RGBToAnsiColorControlCode colorMap  = ImageViewerFactory.enhanced(colorMapDDLB.getValue(), enhance.getValue());
                        String gradientStr                  = currentGradientTextBox.getValue();
                        if (gradientStr==null || gradientStr.trim().length() == 0) {
                            gradientStr = gradientsDDLB.getValue();
                        }

                        Component<?> imgViewer;
                        ElapsedTime imgGenerateTime = ElapsedTime.start();
                        if (toPlotOrNot != null && colorMap != null && gradientStr != null) {
                            if (imageRendererTypeDDLB.getValue().equals(RenderType.BLOCK)) {
                                imgViewer = ImageViewerFactory.simpleImageToBlocksView(imageToView, newImageSize, toPlotOrNot, colorMap);
                            } else  if (imageRendererTypeDDLB.getValue().equals(RenderType.BRAILLE)) {
                                imgViewer = ImageViewerFactory.simpleImageToBrailleView(imageToView, newImageSize, toPlotOrNot, colorMap);
                            } else if (imageRendererTypeDDLB.getValue().equals(RenderType.ASCII)) {
                                imgViewer = ImageViewerFactory.simpleImageToStringView(imageToView, newImageSize, toPlotOrNot, colorMap, gradientStr);
                            } else {
                                imgViewer = new TextComponent("Image renderer type not defined");
                            }
                        } else {
                            imgViewer = ImageViewerFactory.fromImage(imageToView, newImageSize);
                        }
                        Logging.info("\n\n-------------------------\ngenerated image time: " + imgGenerateTime.elapsed()+"\n--------------------------------\n");
                        tApp.getEventBus().appendIdleEventHandler( new OnIdleEventEventHandler.OneTime((te)-> {
                            sc.setTitle("");
                            sc.setComponentBeingViewed(imgViewer);
                        } ));

                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                }).start();
            };

            buildImageViewer.accept(desiredImgSize);

            BiConsumer<TUIApp, Dimension> baseResizeAction = tApp.getResizeAction();

            tApp.setOnResizeAction( (ptApp, newSize) ->{
                baseResizeAction.accept(ptApp, newSize);
                sc.resize(  new Dimension.Simple(newSize.getHeight()-4, newSize.getWidth()));
                currentGradientTextBox.resize(new Dimension.Simple(1,sc.getWidth()-20));
                buildImageViewer.accept(newSize);
            } );

            TimedRequestedController throttledOptionChangedHandler = (new TimedRequestedController(()->buildImageViewer.accept((Dimension)sc)) {
                @Override
                protected boolean isRequestDifferentFromPrevious() {
                    return true;
                }
                
            }).setTimerDelayMillis(500);

            EventHandler onOptionChanged = (te)->throttledOptionChangedHandler.onRequest(te.getEventBus());

            plotPredicatesDDLB.onChange(onOptionChanged);
            colorMapDDLB.onChange(onOptionChanged);
            enhance.onChange(onOptionChanged);

            gradientsDDLB.onChange((te)->{
                                            currentGradientTextBox.setText( gradientsDDLB.getValue() );
                                            onOptionChanged.handle(te);
                                         });

            currentGradientTextBox.onChange(onOptionChanged);

            reverseGradientText.onChange((te)->{
                StringBuilder sb = new StringBuilder(currentGradientTextBox.getValue());  
                currentGradientTextBox.setText(sb.reverse().toString());
                onOptionChanged.handle(te);
            });

            imageRendererTypeDDLB.onChange((te)->{
                if (imageRendererTypeDDLB.getValue().equals(RenderType.BLOCK) ||
                    imageRendererTypeDDLB.getValue().equals(RenderType.BRAILLE)) {
                    currentGradientTextBox.hide();
                    gradientLabel.hide();
                    reverseGradientText.hide();
                    gradientsDDLB.hide();
                    //tApp.doRefreshCanvasIfModified();
                } else {
                    currentGradientTextBox.show();
                    gradientLabel.show();
                    reverseGradientText.show();
                    gradientsDDLB.show();
                    //tApp.doRefreshCanvasIfModified();
                }
                onOptionChanged.handle(te);
            });
            
            
            Consumer<TerminalEvent<?>> save1 = (te)->{
                // app.getMainApplicationPanel()

                Component<?> imgComponent = sc.getComponentBeingViewed();

                StringCanvasBackEnd canvasBackEndToStr = new StringCanvasBackEnd();
                Canvas canvasToStr = new Canvas(canvasBackEndToStr);
                canvasToStr.setEmptyChar(' ');
                canvasToStr.setSize(imgComponent);
                canvasToStr.addComponentSegments(imgComponent);
                canvasToStr.refresh();
                String content = canvasBackEndToStr.toString();

                String filename = outputFileName(args);
                try {
                    if (new File(filename).exists()) {
                        new File(filename).delete();
                    }
                    Files.write( Paths.get(filename), content.getBytes(), StandardOpenOption.CREATE_NEW);
                    Dialog.info("Saved to file:\n\n"+outputFileName(args)+" ").ok().show(tApp);
                } catch (IOException e) {
                    Dialog.error("EXCEPTION:\n"+e).ok().show(tApp);
                }
            };
            
            Consumer<TerminalEvent> save2 = (te)->{
                // app.getMainApplicationPanel()

                Component<?> imgComponent = reverseGradientText;//sc; //.getComponentBeingViewed();

                StringCanvasBackEnd canvasBackEndToStr = new StringCanvasBackEnd();
                Canvas canvasToStr = new Canvas(canvasBackEndToStr);
                canvasToStr.setSize(imgComponent);
                canvasToStr.addComponentSegments(imgComponent);
                canvasToStr.refresh();
                String content = canvasBackEndToStr.toString();

                String filename = outputFileName(args);

                try {
                    
                    if (new File(filename).exists()) {
                        new File(filename).delete();
                    }
                    Files.write( Paths.get(filename), content.getBytes(), StandardOpenOption.CREATE_NEW);
                    Dialog.info("Saved to file:\n\n"+outputFileName(args)+" ").ok().show(tApp);
                } catch (IOException e) {
                    Dialog.error("EXCEPTION:\n"+e).ok().show(tApp);
                }
            };
            
            saveButton.onChange((te)->{
                // app.getMainApplicationPanel()
                
                save1.accept(te);
                //save2.accept(te);
                
            });

            ScreenCanvasBackend canvasBackend = ((ScreenCanvasBackend)tApp.getCanvas().getCanvasBackend());

        }).start();

    }

    private static Image getFileData(String[] args) throws IOException {
        if (args.length == 0) {
            System.err.println("Filename not specified");
            System.exit(1);
        }
        
        String fileName = args[0]; 

        if (fileName.equalsIgnoreCase("GENERATE")) {
            return genImageData();
        }

        if (fileName.equalsIgnoreCase("GENERATESHAPES")) {
            return genImageData2();
        }

        // TODO: validation required (file exists etc)

        // byte[] fileByteData = Files.readAllBytes(Paths.get(fileName));

        BufferedImage image = ImageIO.read(new File(fileName));
        return image;
    }
    
    private static String outputFileName(String[] args) {
        if (args.length < 2) {
            return "sampleFileIMG.txt";
        }
        return args[1];
    }

    private static Image genImageData() {
        return getCircle(500,600);
    }

    private static Image genImageData2() {
        BufferedImage image = new BufferedImage(500, 600, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics2D = image.createGraphics();

      //  BasicShapes.doDrawing(graphics2D);

        graphics2D.setColor(java.awt.Color.WHITE);
        graphics2D.setStroke(new BasicStroke(5));
        
        graphics2D.drawLine(10, 20, 500, 200);
        graphics2D.drawLine(500, 200, 10, 100);
        graphics2D.drawLine(10, 100, 500, 200);

        return image;
    }
    
    static BufferedImage getCircle(int width, int height) {

        BufferedImage bufferedImage = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        java.awt.Color transparent = new java.awt.Color(0x00FFFFFF, true);

        java.awt.Color fg = java.awt.Color.white;

        Graphics2D g = (Graphics2D) bufferedImage.getGraphics();
        //trying to make the bufferedImage transparent 
        //g.setComposite(AlphaComposite.Src);
        g.setColor(fg);
        //g.setBackground(transparent);
        g.fillRect(0, 0, bufferedImage.getWidth(), bufferedImage.getHeight());
        //drawing the circle 
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        float dash1[] = {10.0f};
        BasicStroke dashed =
                new BasicStroke(1.0f,
                                BasicStroke.CAP_BUTT,
                                BasicStroke.JOIN_MITER,
                                10.0f, dash1, 0.0f);
        g.setStroke(dashed);

        return bufferedImage;
    }

}
